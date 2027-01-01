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
import com.cobblemon.mod.common.battles.actor.TrainerBattleActor;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.util.PlayerExtensionsKt;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Raids: cada jugador tiene su combate contra el mismo boss y todos comparten su vida. */
public final class Raids {
    private static final class Fight {
        boolean hidden;
        PokemonBattle battle;
        BattlePokemon boss;
        TrainerBattleActor actor;
        int age;
        float scale = 1.0F;
    }

    private static final class Raid {
        final String id = UUID.randomUUID().toString();
        TrainerEntity npc;
        final Set<UUID> participants = new HashSet<>();
        final Map<UUID, Fight> fights = new HashMap<>();
        int idle;
        boolean won;
    }

    /** Segundos sin ningún combate tras los que el boss recupera toda su vida. */
    private static final int RESET_TICKS = 60 * 20;
    private static final double RADIUS = 15;
    private static final Map<UUID, Raid> ACTIVE = new HashMap<>();

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(Raids::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> ACTIVE.clear());
    }

    private static void tell(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal(text));
    }

    /** Con un solo clic entran a la raid todos los jugadores a RADIUS bloques o menos del boss. */
    static void join(ServerPlayer starter, TrainerEntity npc) {
        // Con una batalla en curso no entra nadie más
        Raid running = ACTIVE.get(npc.getUUID());
        if (running != null && !running.fights.isEmpty()) {
            if (!running.fights.containsKey(starter.getUUID())) tell(starter, "La raid ya está en combate");
            return;
        }
        enter(starter, npc);
        Raid raid = ACTIVE.get(npc.getUUID());
        if (raid == null || !raid.fights.containsKey(starter.getUUID())) return;
        var nearby = starter.serverLevel().players().stream()
                .filter(p -> p != starter && p.isAlive() && !p.isSpectator() && p.distanceToSqr(npc) <= RADIUS * RADIUS)
                .sorted(java.util.Comparator.comparingDouble((ServerPlayer p) -> p.distanceToSqr(npc)))
                .toList();
        for (ServerPlayer player : nearby) enter(player, npc);
        announce(npc);
        // Con todos dentro, se los aleja del boss (50% más que con un NPC: unos 9 bloques)
        for (UUID id : raid.fights.keySet()) {
            ServerPlayer player = starter.getServer().getPlayerList().getPlayer(id);
            if (player != null) Battles.push(player, npc, 1.125);
        }
    }

    /** Estruendo, explosión y un anillo de fuego alrededor del boss al empezar la raid. */
    private static void announce(TrainerEntity npc) {
        if (!(npc.level() instanceof ServerLevel level)) return;
        double x = npc.getX(), y = npc.getY(), z = npc.getZ();
        // Explosión grave más trueno lento, para que suene a terremoto
        level.playSound(null, x, y, z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 2.0F, 0.6F);
        level.playSound(null, x, y, z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.HOSTILE, 1.5F, 0.5F);
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, x, y + 1, z, 1, 0, 0, 0, 0);
        for (int i = 0; i < 72; i++) {
            double angle = Math.PI * 2 * i / 72;
            level.sendParticles(ParticleTypes.FLAME, x + Math.cos(angle) * 4, y + 0.2, z + Math.sin(angle) * 4,
                    3, 0.1, 0.4, 0.1, 0.02);
        }
    }

    private static void enter(ServerPlayer player, TrainerEntity npc) {
        TrainerConfig config = npc.config;
        if (PlayerExtensionsKt.isInBattle(player)) return;
        if (config.team.isBlank()) { tell(player, "Este boss todavía no tiene equipo"); return; }
        if (config.maxWins > 0 && config.wins.getOrDefault(player.getUUID(), 0) >= config.maxWins) {
            Achievements.awardNpc(player, config);
            tell(player, "Ya venciste a este boss el máximo de veces (" + config.maxWins + ")");
            return;
        }
        Raid raid = ACTIVE.get(npc.getUUID());
        if (raid != null && raid.won) return;
        if (raid != null && raid.fights.containsKey(player.getUUID())) return;
        if (raid != null && !raid.participants.contains(player.getUUID())
                && raid.participants.size() >= config.raidMaxPlayers) {
            tell(player, "La raid está llena (" + config.raidMaxPlayers + " jugadores)");
            return;
        }
        var team = TeamBuilder.build(config.team);
        if (!team.errors().isEmpty() || team.pokemon().isEmpty()) {
            tell(player, "El equipo del boss tiene errores: " + String.join("; ", team.errors()));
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
                bp = BattlePokemon.Companion.safeCopyOf(p);
                bp.getEffectedPokemon().setLevel(50);
                bp.getEffectedPokemon().heal();
            } else {
                bp = BattlePokemon.Companion.playerOwned(p);
            }
            (bp.getHealth() > 0 ? mine : fainted).add(bp);
        }
        if (mine.isEmpty()) { tell(player, "Necesitas al menos 1 Pokémon sano"); return; }
        mine.addAll(fainted);

        Pokemon first = team.pokemon().get(0);
        if (config.level50) {
            first.setLevel(50);
            first.heal();
        }
        BattlePokemon boss = BattlePokemon.Companion.safeCopyOf(first);
        hideHeldItem(boss.getEffectedPokemon());
        TrainerBattleActor actor = new RaidActor(npc, List.of(boss), new TrainerAI());
        var result = BattleRegistry.startBattle(BattleFormat.Companion.getGEN_9_SINGLES(),
                new BattleSide(new PlayerBattleActor(player.getUUID(), mine)), new BattleSide(actor), false);
        if (result instanceof ErroredBattleStart error) {
            error.sendTo(player, message -> message);
            return;
        }
        result.ifSuccessful(battle -> {
            Raid current = ACTIVE.computeIfAbsent(npc.getUUID(), id -> create(npc));
            Fight fight = new Fight();
            fight.battle = battle;
            fight.boss = boss;
            fight.actor = actor;
            current.fights.put(player.getUUID(), fight);
            current.participants.add(player.getUUID());
            current.idle = 0;
            // La vida crece con cada jugador: se actualizan todos los combates
            current.fights.values().forEach(f -> apply(current, f));
            Battles.say(player, npc, Battles.GREET);
            if (!config.music.isBlank()) ServerPlayNetworking.send(player, new Network.Music(config.music));
            return kotlin.Unit.INSTANCE;
        });
    }

    /** True mientras algún jugador esté peleando contra este boss. */
    public static boolean isFighting(UUID npc) {
        Raid raid = ACTIVE.get(npc);
        return raid != null && !raid.fights.isEmpty();
    }

    /** El NPC del boss que salió al combate, o null si la entidad no es de una raid. */
    public static TrainerEntity bossOwner(Entity entity) {
        for (Raid raid : ACTIVE.values()) {
            for (Fight fight : raid.fights.values()) {
                if (fight.boss.getEntity() == entity) return raid.npc;
            }
        }
        return null;
    }

    /** El boss sale a tamaño normal y crece durante unos 2 segundos. */
    private static void grow(Fight fight, double size) {
        var entity = fight.boss.getEntity();
        if (entity == null) return;
        // Las copias sobrantes quedan diminutas además de invisibles
        if (fight.hidden) {
            if (fight.scale != 0.01F) {
                fight.scale = 0.01F;
                entity.getPokemon().setScaleModifier(fight.scale);
                entity.refreshDimensions();
            }
            return;
        }
        if (Math.abs(fight.scale - size) < 0.001) return;
        float step = (float) Math.max(0.01, Math.abs(size - 1.0) / 40.0);
        fight.scale = fight.scale < size ? Math.min((float) size, fight.scale + step)
                : Math.max((float) size, fight.scale - step);
        entity.getPokemon().setScaleModifier(fight.scale);
        entity.refreshDimensions();
    }

    /** Sin vida, el boss pierde su objeto antes de morir para que no pueda soltarlo. */
    private static void stripHeldItem(BattlePokemon boss) {
        if (!boss.getEffectedPokemon().heldItem().isEmpty()) boss.getEffectedPokemon().removeHeldItem();
        var entity = boss.getEntity();
        if (entity != null) {
            for (EquipmentSlot slot : EquipmentSlot.values()) entity.setItemSlot(slot, ItemStack.EMPTY);
        }
    }

    /** Oculta el objeto equipado (megapiedra, etc.) sin quitarlo. */
    private static void hideHeldItem(Pokemon pokemon) {
        try {
            pokemon.getClass().getMethod("setHeldItemVisible", boolean.class).invoke(pokemon, false);
        } catch (ReflectiveOperationException e) {
            LoggerFactory.getLogger("kekemon_trainers").warn("KEKEMON raid: no se pudo ocultar el objeto del boss", e);
        }
    }

    /** El boss es una copia: al terminar su combate se quita del mundo. */
    private static void discardBoss(Fight fight) {
        var entity = fight.boss.getEntity();
        if (entity != null) entity.discard();
    }

    private static Raid create(TrainerEntity npc) {
        Raid raid = new Raid();
        raid.npc = npc;
        return raid;
    }

    private static void apply(Raid raid, Fight fight) {
        TrainerConfig config = raid.npc.config;
        double hp = config.raidHp / 100.0 * (1 + config.raidPerPlayer / 100.0 * (raid.participants.size() - 1));
        // 20% más de vida sobre lo configurado
        hp *= 1.2;
        try {
            RaidEngine.apply(fight.battle.getBattleId(), raid.id, hp,
                    1 + config.raidAttack / 100.0, 1 + config.raidDefence / 100.0);
        } catch (Throwable e) {
            LoggerFactory.getLogger("kekemon_trainers").error("KEKEMON raid: no se pudo ajustar el boss", e);
        }
    }

    private static void tick(MinecraftServer server) {
        var iterator = ACTIVE.values().iterator();
        while (iterator.hasNext()) {
            Raid raid = iterator.next();
            if (raid.npc.isRemoved()) {
                finish(server, raid);
                iterator.remove();
                continue;
            }
            var fights = raid.fights.entrySet().iterator();
            boolean defeated = false;
            // Todos los combates comparten lugar: solo se ve un boss
            boolean shown = false;
            for (Fight fight : raid.fights.values()) {
                var entity = fight.boss.getEntity();
                if (entity == null) continue;
                entity.setInvisible(shown);
                if (shown) entity.setCustomNameVisible(false);
                fight.hidden = shown;
                shown = true;
            }
            while (fights.hasNext()) {
                var entry = fights.next();
                Fight fight = entry.getValue();
                // El combate puede tardar en existir en el motor: se reintenta un par de veces
                if (++fight.age == 5 || fight.age == 30) apply(raid, fight);
                float ratio = fight.boss.getHealth() / (float) Math.max(1, fight.boss.getMaxHealth());
                // 10% más grande por cada jugador adicional
                grow(fight, raid.npc.config.raidSize * (1 + 0.1 * Math.max(0, raid.participants.size() - 1)));
                if (ratio <= 0) {
                    defeated = true;
                    stripHeldItem(fight.boss);
                }
                PokemonBattle battle = fight.battle;
                if (!battle.getEnded() && BattleRegistry.getBattle(battle.getBattleId()) != null) continue;

                ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
                if (player != null) {
                    ServerPlayNetworking.send(player, new Network.Music(""));
                    var winners = battle.getWinners();
                    if (!winners.isEmpty()) {
                        if (winners.contains(fight.actor)) Battles.say(player, raid.npc, Battles.WIN);
                        else defeated = true;
                    }
                }
                discardBoss(fight);
                fights.remove();
            }
            if (defeated && !raid.won) {
                raid.won = true;
                reward(server, raid);
            }
            if (raid.fights.isEmpty() && (raid.won || ++raid.idle > RESET_TICKS)) {
                iterator.remove();
            }
        }
    }

    /** Premia a todos los que participaron y cierra los combates que sigan abiertos. */
    private static void reward(MinecraftServer server, Raid raid) {
        TrainerConfig config = raid.npc.config;
        for (UUID id : raid.participants) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null) continue;
            if (!config.muteDefeat) Battles.say(player, raid.npc, Battles.LOSE);
            Achievements.awardNpc(player, config);
            config.wins.merge(id, 1, Integer::sum);
            Rewards.give(player, config.rewards);
        }
        for (Fight fight : raid.fights.values()) {
            // El que dio el último golpe termina solo, con su animación
            if (fight.boss.getHealth() > 0 && !fight.battle.getEnded()) fight.battle.stop();
        }
    }

    private static void finish(MinecraftServer server, Raid raid) {
        for (var entry : raid.fights.entrySet()) {
            if (!entry.getValue().battle.getEnded()) entry.getValue().battle.stop();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player != null) ServerPlayNetworking.send(player, new Network.Music(""));
        }
    }
}
