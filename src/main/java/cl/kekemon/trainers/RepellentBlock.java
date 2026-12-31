package cl.kekemon.trainers;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

/** Impide que aparezcan Pokémon salvajes dentro de su radio y ahuyenta a los que entran (ver Repellents). */
public class RepellentBlock extends Block {
    public static final int MIN = 2, MAX = 32;
    public static final IntegerProperty RADIUS = IntegerProperty.create("radius", MIN, MAX);

    public RepellentBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(RADIUS, 8));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(RADIUS);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server) Repellents.of(server).put(pos, state.getValue(RADIUS));
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (level instanceof ServerLevel server && !state.is(next.getBlock())) Repellents.of(server).remove(pos);
        super.onRemove(state, level, pos, next, moved);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        if (level instanceof ServerLevel server && placer instanceof Player player) {
            Repellents.of(server).setOwner(pos, player.getUUID());
        }
    }

    /** Click: radio +1. Shift + click con la mano vacía: +5. Al pasar de 32 vuelve a 2. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!Repellents.of((ServerLevel) level).canUse(pos, player)) {
            player.displayClientMessage(Component.literal("Este repelente no es tuyo"), true);
            return InteractionResult.SUCCESS;
        }
        int radius = state.getValue(RADIUS) + (player.isShiftKeyDown() ? 5 : 1);
        if (radius > MAX) radius = state.getValue(RADIUS) == MAX ? MIN : MAX;
        level.setBlock(pos, state.setValue(RADIUS, radius), Block.UPDATE_ALL);
        Repellents.of((ServerLevel) level).put(pos, radius);
        player.displayClientMessage(Component.literal("Repelente: radio " + radius), true);

        // Dibuja el círculo para ver hasta dónde llega
        int points = radius * 8;
        for (int i = 0; i < points; i++) {
            double angle = Math.PI * 2 * i / points;
            ((ServerLevel) level).sendParticles((ServerPlayer) player, ParticleTypes.END_ROD, true,
                    pos.getX() + 0.5 + Math.cos(angle) * radius, pos.getY() + 1.2,
                    pos.getZ() + 0.5 + Math.sin(angle) * radius, 1, 0, 0, 0, 0);
        }
        return InteractionResult.SUCCESS;
    }
}
