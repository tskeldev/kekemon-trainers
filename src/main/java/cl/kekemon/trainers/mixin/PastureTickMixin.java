package cl.kekemon.trainers.mixin;

import cl.kekemon.trainers.PastureYield;
import com.cobblemon.mod.common.block.PastureBlock;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = PastureBlock.class, remap = false)
public abstract class PastureTickMixin {
    @Inject(method = {"getTicker", "method_31645"}, at = @At("RETURN"), cancellable = true)
    private <T extends net.minecraft.world.level.block.entity.BlockEntity> void kekemon$wrap(
            Level level, BlockState state, BlockEntityType<T> type,
            CallbackInfoReturnable<BlockEntityTicker<T>> info) {
        BlockEntityTicker<T> original = info.getReturnValue();
        if (original == null || level.isClientSide) return;
        info.setReturnValue((tickLevel, pos, tickState, entity) -> {
            original.tick(tickLevel, pos, tickState, entity);
            if (tickLevel instanceof ServerLevel server) PastureYield.tick(server, pos, entity);
        });
    }
}
