package cl.kekemon.trainers.mixin;

import com.cobblemon.mod.common.entity.pokemon.PokemonServerDelegate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Las copias de combate debilitadas no sueltan su objeto ni su botín. */
@Mixin(value = PokemonServerDelegate.class, remap = false)
public class PokemonDropsMixin {
    @Inject(method = "doDeathDrops", at = @At("HEAD"), cancellable = true)
    private void kekemon$noDrops(CallbackInfo info) {
        // Cobblemon marca como copia de combate a todo Pokémon de NPC, boss o copia a nivel 50
        if (((PokemonServerDelegate) (Object) this).getEntity().getPokemon().isBattleClone()) info.cancel();
    }
}
