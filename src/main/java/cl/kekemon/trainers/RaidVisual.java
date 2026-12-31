package cl.kekemon.trainers;

import cl.kekemon.trainers.battle.Battles;
import cl.kekemon.trainers.battle.Raids;
import cl.kekemon.trainers.battle.TeamBuilder;
import com.cobblemon.mod.common.CobblemonEntities;
import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.battles.BattleStartedEvent;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** El Pokémon gigante que se ve en el lugar de un NPC raid. */
public final class RaidVisual {
    private static final String TAG = "kekemon_raid_visual";

    private record Visual(TrainerEntity npc, PokemonEntity entity, String key) {}

    private static final Map<UUID, Visual> ACTIVE = new HashMap<>();
    private static final List<Entity> STALE = new ArrayList<>();

    static void register() {
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            ACTIVE.clear();
            STALE.clear();
        });
        // Un gigante guardado en el mundo de una sesión anterior sobra: se crea otro
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity.getTags().contains(TAG)
                    && ACTIVE.values().stream().noneMatch(v -> v.entity() == entity)) STALE.add(entity);
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            if (!(entity instanceof TrainerEntity)) return;
            Visual visual = ACTIVE.remove(entity.getUUID());
            if (visual != null) STALE.add(visual.entity());
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (STALE.isEmpty()) return;
            var copy = new ArrayList<>(STALE);
            STALE.clear();
            copy.forEach(Entity::discard);
        });
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (level.isClientSide) return InteractionResult.PASS;
            TrainerEntity boss = Raids.bossOwner(entity);
            if (boss == null && !entity.getTags().contains(TAG)) return InteractionResult.PASS;
            if (player.getItemInHand(hand).is(KekemonTrainers.CONFIG_CUBE)) return InteractionResult.PASS;
            if (hand == InteractionHand.MAIN_HAND && (boss != null ? boss : owner(entity)) instanceof TrainerEntity npc) {
                Battles.challenge((ServerPlayer) player, npc);
            }
            return InteractionResult.SUCCESS;
        });
        // Nadie puede iniciar un combate salvaje contra el gigante
        Function1<BattleStartedEvent.Pre, Unit> handler = event -> {
            for (var actor : event.getBattle().getActors()) {
                for (var pokemon : actor.getPokemonList()) {
                    var entity = pokemon.getEntity();
                    if (entity != null && entity.getTags().contains(TAG)) event.cancel();
                }
            }
            return Unit.INSTANCE;
        };
        CobblemonEvents.BATTLE_STARTED_PRE.subscribe(Priority.NORMAL, handler);
    }

    /** El NPC al que pertenece un gigante; cualquier otra entidad se devuelve igual. */
    static Entity owner(Entity entity) {
        for (Visual visual : ACTIVE.values()) {
            if (visual.entity() == entity) return visual.npc();
        }
        return entity;
    }

    static void remove(TrainerEntity npc) {
        Visual visual = ACTIVE.remove(npc.getUUID());
        if (visual != null) visual.entity().discard();
    }

    static void update(TrainerEntity npc) {
        TrainerConfig config = npc.config;
        Visual visual = ACTIVE.get(npc.getUUID());
        if (!config.raid || !config.raidPokemon || config.team.isBlank()) {
            if (visual != null) {
                remove(npc);
                npc.setInvisible(false);
                npc.setCustomNameVisible(true);
            }
            return;
        }
        String key = config.raidModel + "|" + config.team + "|" + npc.getName().getString();
        if (visual == null || visual.entity().isRemoved() || !visual.key().equals(key)) {
            remove(npc);
            visual = create(npc, key);
            if (visual == null) return;
        }
        npc.setInvisible(true);
        npc.setCustomNameVisible(false);
        PokemonEntity giant = visual.entity();
        // Durante el combate se ve el boss que sale a pelear
        boolean fighting = Raids.isFighting(npc.getUUID());
        giant.setInvisible(fighting);
        giant.setCustomNameVisible(!fighting);
        giant.moveTo(npc.getX(), npc.getY(), npc.getZ(), npc.getYRot(), 0.0F);
        giant.setYHeadRot(npc.getYHeadRot());
        giant.setYBodyRot(npc.getYRot());
    }

    private static Visual create(TrainerEntity npc, String key) {
        TrainerConfig config = npc.config;
        String text = config.raidModel.isBlank()
                ? config.team.replace("\r", "").strip().split("\n\\s*\n")[0]
                : config.raidModel.strip();
        // Sin el objeto (" @ ..." de la primera línea) para que no se vea
        var built = TeamBuilder.build(text.replaceFirst(" @ [^\r\n]*", "")).pokemon();
        if (built.isEmpty()) return null;
        Pokemon pokemon = built.get(0);
        PokemonProperties.Companion.parse("uncatchable=yes").apply(pokemon);

        PokemonEntity giant = new PokemonEntity((ServerLevel) npc.level(), pokemon, CobblemonEntities.POKEMON);
        giant.moveTo(npc.getX(), npc.getY(), npc.getZ(), npc.getYRot(), 0.0F);
        giant.setNoAi(true);
        giant.setNoGravity(true);
        giant.setInvulnerable(true);
        giant.setPersistenceRequired();
        giant.addTag(TAG);
        giant.setCustomName(npc.getName());
        giant.setCustomNameVisible(true);
        Visual visual = new Visual(npc, giant, key);
        ACTIVE.put(npc.getUUID(), visual);
        npc.level().addFreshEntity(giant);
        return visual;
    }
}
