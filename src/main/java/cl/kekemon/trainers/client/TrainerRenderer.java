package cl.kekemon.trainers.client;

import cl.kekemon.trainers.TrainerEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;

public class TrainerRenderer extends LivingEntityRenderer<TrainerEntity, PlayerModel<TrainerEntity>> {
    private final PlayerModel<TrainerEntity> wide;
    private final PlayerModel<TrainerEntity> slim;

    public TrainerRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false), 0.5F);
        wide = model;
        slim = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER_SLIM), true);
    }

    @Override
    public void render(TrainerEntity entity, float yaw, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int light) {
        model = Skins.get(entity.getUUID()).slim() ? slim : wide;
        super.render(entity, yaw, partialTick, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(TrainerEntity entity) {
        return Skins.get(entity.getUUID()).texture();
    }

    @Override
    protected boolean shouldShowName(TrainerEntity entity) { return entity.hasCustomName(); }
}
