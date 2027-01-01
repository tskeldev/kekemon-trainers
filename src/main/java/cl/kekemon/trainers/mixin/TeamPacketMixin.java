package cl.kekemon.trainers.mixin;

import com.cobblemon.mod.common.net.messages.client.battle.BattleUpdateTeamPokemonPacket;
import com.cobblemon.mod.common.pokemon.Pokemon;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * El paquete se codifica en el hilo de red mientras el servidor aún puede estar cambiando
 * los datos del Pokémon (por ejemplo al megaevolucionar). Se reintenta en vez de desconectar.
 */
@Mixin(value = BattleUpdateTeamPokemonPacket.class, remap = false)
public class TeamPacketMixin {
    @Inject(method = "encode", at = @At("HEAD"), cancellable = true, require = 0)
    private void kekemon$retry(RegistryFriendlyByteBuf buffer, CallbackInfo info) {
        Pokemon pokemon = ((BattleUpdateTeamPokemonPacket) (Object) this).getPokemon();
        int start = buffer.writerIndex();
        for (int attempt = 1; ; attempt++) {
            try {
                Pokemon.Companion.getS2C_CODEC().encode(buffer, pokemon);
                info.cancel();
                return;
            } catch (RuntimeException e) {
                buffer.writerIndex(start);
                if (attempt >= 20) throw e;
                try {
                    Thread.sleep(2);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
        }
    }
}
