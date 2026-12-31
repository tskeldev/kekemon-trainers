package cl.kekemon.trainers.mixin;

import cl.kekemon.trainers.battle.DropGuard;
import com.cobblemon.mod.common.entity.pokemon.PokemonServerDelegate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Los Pokémon debilitados en combates entre entrenadores no sueltan objetos ni botín. */
@Mixin(value = PokemonServerDelegate.class, remap = false)
public class PokemonDropsMixin {
    @Inject(method = "doDeathDrops", at = @At("HEAD"), cancellable = true)
    private void kekemon$noDrops(CallbackInfo info) {
        if (DropGuard.isProtected(((PokemonServerDelegate) (Object) this).getEntity())) info.cancel();
    }
}
