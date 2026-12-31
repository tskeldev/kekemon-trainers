package cl.kekemon.trainers;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;

public class TrainerEggItem extends Item {
    private final boolean raid;

    public TrainerEggItem(Properties properties, boolean raid) {
        super(properties);
        this.raid = raid;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        var player = context.getPlayer();
        if (player == null) return InteractionResult.PASS;
        if (context.getLevel().isClientSide) return InteractionResult.SUCCESS;
        if (!KekemonTrainers.canEdit(player)) return InteractionResult.FAIL;

        TrainerEntity npc = KekemonTrainers.TRAINER.create(context.getLevel());
        if (npc == null) return InteractionResult.FAIL;
        BlockPos pos = context.getClickedPos().relative(context.getClickedFace());
        float yaw = player.getYRot() + 180.0F;
        npc.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, yaw, 0.0F);
        npc.setYHeadRot(yaw);
        npc.setYBodyRot(yaw);
        npc.config.raid = raid;
        npc.setCustomName(Component.literal(raid ? "Boss" : "Entrenador"));
        npc.setCustomNameVisible(true);
        context.getLevel().addFreshEntity(npc);
        if (!player.getAbilities().instabuild) context.getItemInHand().shrink(1);
        return InteractionResult.CONSUME;
    }
}
