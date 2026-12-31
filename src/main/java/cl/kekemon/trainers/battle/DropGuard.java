package cl.kekemon.trainers.battle;

import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.battles.model.actor.ActorType;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.battles.BattleStartedEvent;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;

/** Marca a los Pokémon de combates sin salvajes (NPC, raid o entre jugadores) para que no suelten nada. */
public final class DropGuard {
    private static final String MARK = "kekemon_nodrop";

    public static void register() {
        Function1<BattleStartedEvent.Pre, Unit> handler = event -> {
            for (var actor : event.getBattle().getActors()) {
                if (actor.getType() == ActorType.WILD) return Unit.INSTANCE;
            }
            for (var actor : event.getBattle().getActors()) {
                for (var pokemon : actor.getPokemonList()) {
                    pokemon.getEffectedPokemon().getPersistentData().putBoolean(MARK, true);
                }
            }
            return Unit.INSTANCE;
        };
        CobblemonEvents.BATTLE_STARTED_PRE.subscribe(Priority.NORMAL, handler);
    }

    public static boolean isProtected(PokemonEntity entity) {
        return entity.getPokemon().getPersistentData().getBoolean(MARK);
    }
}
