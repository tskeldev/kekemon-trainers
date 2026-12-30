package cl.kekemon.trainers.client;

import cl.kekemon.trainers.TrainerEntity;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;

/** Modelo de jugador. La skin personalizada llega en la próxima etapa. */
public class TrainerRenderer extends LivingEntityRenderer<TrainerEntity, PlayerModel<TrainerEntity>> {
    private static final ResourceLocation SKIN =
            ResourceLocation.withDefaultNamespace("textures/entity/player/wide/steve.png");

    public TrainerRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false), 0.5F);
    }

    @Override
    public ResourceLocation getTextureLocation(TrainerEntity entity) { return SKIN; }

    @Override
    protected boolean shouldShowName(TrainerEntity entity) { return entity.hasCustomName(); }
}
