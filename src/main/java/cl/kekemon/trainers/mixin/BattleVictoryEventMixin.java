package cl.kekemon.trainers.mixin;

import cl.kekemon.trainers.battle.TrainerActor;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.api.events.battles.BattleVictoryEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/**
 * Los scripts de victoria de otros datapacks tratan todo actor "NPC" como un NPC de Cobblemon y
 * revientan el servidor con nuestros entrenadores: se les entrega la lista de NPCs vacía.
 */
@Mixin(value = BattleVictoryEvent.class, remap = false)
public class BattleVictoryEventMixin {
    @SuppressWarnings({"unchecked", "rawtypes"})
    @Inject(method = "<init>", at = @At("RETURN"))
    private void kekemon$hideTrainers(CallbackInfo info) {
        BattleVictoryEvent event = (BattleVictoryEvent) (Object) this;
        boolean ours = false;
        for (BattleActor actor : event.getWinners()) ours |= actor instanceof TrainerActor;
        for (BattleActor actor : event.getLosers()) ours |= actor instanceof TrainerActor;
        if (!ours) return;
        Map context = event.getContext();
        // En estos combates no hay salvajes, así que esa lista viene vacía y sirve de reemplazo
        Object empty = context.get("wild_pokemon");
        if (empty == null) return;
        for (String key : new String[]{"npc_winners", "npc_losers", "npcs"}) {
            if (context.containsKey(key)) context.put(key, empty);
        }
    }
}
