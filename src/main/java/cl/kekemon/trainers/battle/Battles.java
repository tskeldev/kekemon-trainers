package cl.kekemon.trainers.battle;

import cl.kekemon.trainers.Achievements;
import cl.kekemon.trainers.Network;
import cl.kekemon.trainers.TrainerConfig;
import cl.kekemon.trainers.TrainerEntity;
import cl.kekemon.trainers.ai.TrainerAI;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.battles.BattleFormat;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.BattleSide;
import com.cobblemon.mod.common.battles.ErroredBattleStart;
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.util.PlayerExtensionsKt;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class Battles {
    private static final class Session {
        PokemonBattle battle;
        TrainerEntity npc;
        TrainerActor actor;
        UUID player;
        boolean saidLast;
    }

    static final int GREET = 0, WIN = 1, LOSE = 2, LAST = 3;
    /** Un combate a la vez por NPC. */
    private static final Map<UUID, Session> ACTIVE = new HashMap<>();

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(Battles::tick);
        Raids.register();
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> ACTIVE.clear());
    }

    private static void tell(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal(text));
    }

    public static void challenge(ServerPlayer player, TrainerEntity npc) {
        TrainerConfig config = npc.config;
        if (config.raid) {
            Raids.join(player, npc);
            return;
        }
        if (ACTIVE.containsKey(npc.getUUID())) { tell(player, "Este entrenador ya está combatiendo"); return; }
        if (PlayerExtensionsKt.isInBattle(player)) return;
        if (config.team.isBlank()) { tell(player, "Este entrenador todavía no tiene equipo"); return; }
        if (config.maxWins > 0 && config.wins.getOrDefault(player.getUUID(), 0) >= config.maxWins) {
            // Quien lo venció antes de que existiera el logro también lo recibe
            Achievements.awardNpc(player, config);
            tell(player, "Ya venciste a este entrenador el máximo de veces (" + config.maxWins + ")");
            return;
        }
        var team = TeamBuilder.build(config.team);
        if (!team.errors().isEmpty()) {
            tell(player, "El equipo del NPC tiene errores: " + String.join("; ", team.errors()));
            return;
        }

        List<BattlePokemon> mine = new ArrayList<>();
        List<BattlePokemon> fainted = new ArrayList<>();
        var party = PlayerExtensionsKt.party(player);
        for (int i = 0; i < 6; i++) {
            Pokemon p = party.get(i);
            if (p == null) continue;
            BattlePokemon bp;
            if (config.level50) {
                // Copia a nivel 50: el Pokémon original no cambia
                bp = BattlePokemon.Companion.safeCopyOf(p);
                bp.getEffectedPokemon().setLevel(50);
                bp.getEffectedPokemon().heal();
            } else {
                bp = BattlePokemon.Companion.playerOwned(p);
            }
            (bp.getHealth() > 0 ? mine : fainted).add(bp);
        }
        int needed = config.doubles ? 2 : 1;
        if (mine.size() < needed) { tell(player, "Necesitas al menos " + needed + " Pokémon sanos"); return; }
        if (team.pokemon().size() < needed) { tell(player, "El NPC necesita al menos " + needed + " Pokémon"); return; }
        mine.addAll(fainted);

        List<Pokemon> order = new ArrayList<>(team.pokemon());
        if (config.randomOrder) Collections.shuffle(order);
        List<BattlePokemon> theirs = new ArrayList<>();
        for (Pokemon p : order) {
            if (config.level50) {
                p.setLevel(50);
                p.heal();
            }
            theirs.add(BattlePokemon.Companion.safeCopyOf(p));
        }

        TrainerActor actor = new TrainerActor(npc, theirs, new TrainerAI());
        BattleFormat format = config.doubles
                ? BattleFormat.Companion.getGEN_9_DOUBLES()
                : BattleFormat.Companion.getGEN_9_SINGLES();
        var result = BattleRegistry.startBattle(format,
                new BattleSide(new PlayerBattleActor(player.getUUID(), mine)), new BattleSide(actor), false);
        if (result instanceof ErroredBattleStart error) {
            error.sendTo(player, message -> message);
            return;
        }
        result.ifSuccessful(battle -> {
            Session s = new Session();
            s.battle = battle;
            s.npc = npc;
            s.actor = actor;
            s.player = player.getUUID();
            ACTIVE.put(npc.getUUID(), s);
            say(player, npc, GREET);
            push(player, npc, 0.75);
            if (!config.music.isBlank()) ServerPlayNetworking.send(player, new Network.Music(config.music));
            return kotlin.Unit.INSTANCE;
        });
    }

    /** Empujón en dirección contraria al NPC; 0.75 son unos 6 bloques. */
    static void push(ServerPlayer player, TrainerEntity npc, double speed) {
        double x = player.getX() - npc.getX();
        double z = player.getZ() - npc.getZ();
        double length = Math.sqrt(x * x + z * z);
        if (length < 0.1) {
            var look = net.minecraft.world.phys.Vec3.directionFromRotation(0, player.getYRot());
            x = -look.x;
            z = -look.z;
            length = 1;
        }
        player.stopRiding();
        player.setDeltaMovement(x / length * speed, 0.42, z / length * speed);
        player.hurtMarked = true;
    }

    /** Diálogo del NPC: privado para el rival, o público si así se configuró. */
    static void say(ServerPlayer player, TrainerEntity npc, int which) {
        String text = npc.config.dialog[which].strip();
        if (text.isEmpty()) return;
        Component message = Component.literal("<" + npc.getName().getString() + "> "
                + text.replace("{jugador}", player.getGameProfile().getName()));
        if (npc.config.dialogPublic[which]) {
            player.getServer().getPlayerList().broadcastSystemMessage(message, false);
        } else {
            player.sendSystemMessage(message);
        }
    }

    private static void tick(MinecraftServer server) {
        var iterator = ACTIVE.values().iterator();
        while (iterator.hasNext()) {
            Session s = iterator.next();
            ServerPlayer player = server.getPlayerList().getPlayer(s.player);
            boolean over = s.battle.getEnded() || BattleRegistry.getBattle(s.battle.getBattleId()) == null;
            if (!over) {
                long alive = s.actor.getPokemonList().stream().filter(p -> p.getHealth() > 0).count();
                if (!s.saidLast && alive == 1 && s.actor.getPokemonList().size() > 1 && player != null) {
                    s.saidLast = true;
                    say(player, s.npc, LAST);
                }
                continue;
            }
            iterator.remove();
            if (player != null) ServerPlayNetworking.send(player, new Network.Music(""));
            for (BattlePokemon p : s.actor.getPokemonList()) {
                var entity = p.getEntity();
                if (entity != null) entity.discard();
            }
            var winners = s.battle.getWinners();
            if (player == null || winners.isEmpty()) continue;
            if (winners.contains(s.actor)) {
                say(player, s.npc, WIN);
            } else {
                if (!s.npc.config.muteDefeat) say(player, s.npc, LOSE);
                Achievements.awardNpc(player, s.npc.config);
                s.npc.config.wins.merge(s.player, 1, Integer::sum);
                Rewards.give(player, s.npc.config.rewards);
            }
        }
    }
}
