package cl.kekemon.trainers.mixin;

import cl.kekemon.trainers.battle.RaidActor;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.api.battles.model.actor.EntityBackedBattleActor;
import com.cobblemon.mod.common.battles.ActiveBattlePokemon;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Combates a distancia: cada Pokémon sale frente a su propio entrenador y no a medio camino. */
@Mixin(value = ActiveBattlePokemon.class, remap = false)
public class SendOutPositionMixin {
    @Inject(method = "getSendOutPosition", at = @At("HEAD"), cancellable = true, require = 0)
    private void kekemon$nearOwnTrainer(CallbackInfoReturnable<Vec3> info) {
        ActiveBattlePokemon self = (ActiveBattlePokemon) (Object) this;
        if (!(self.getActor() instanceof EntityBackedBattleActor<?> mine)) return;
        LivingEntity me = mine.getEntity();
        if (me == null) return;
        if (self.getActor() instanceof RaidActor) {
            info.setReturnValue(me.position());
            return;
        }
        if (self.getActor() instanceof RaidActor) {
            info.setReturnValue(me.position());
            return;
        }
        boolean far = false;
        for (BattleActor actor : self.getActor().getSide().getOppositeSide().getActors()) {
            if (actor instanceof EntityBackedBattleActor<?> other && other.getEntity() != null) {
                far |= other.getEntity().level() != me.level() || other.getEntity().distanceToSqr(me) > 32 * 32;
            }
        }
        if (!far) return;
        Vec3 forward = Vec3.directionFromRotation(0, me.getYRot());
        Vec3 side = new Vec3(-forward.z, 0, forward.x);
        // En dobles, el segundo Pokémon sale al lado del primero
        double offset = self.getPNX().endsWith("b") ? 1.5 : -1.5;
        boolean doubles = self.getActor().getBattle().getFormat().getBattleType().getPokemonPerSide() > 1;
        info.setReturnValue(me.position().add(forward.scale(3)).add(side.scale(doubles ? offset : 0)));
    }
}
