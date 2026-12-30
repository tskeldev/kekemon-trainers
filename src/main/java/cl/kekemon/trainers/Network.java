package cl.kekemon.trainers;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public final class Network {
    public static final int MAX_NAME = 48;

    /** Servidor -> cliente: abrir el menú. */
    public record OpenConfig(int entityId, String name) implements CustomPacketPayload {
        public static final Type<OpenConfig> TYPE = new Type<>(KekemonTrainers.id("open_config"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenConfig> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, OpenConfig::entityId,
                ByteBufCodecs.STRING_UTF8, OpenConfig::name,
                OpenConfig::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Cliente -> servidor: guardar cambios. */
    public record SaveConfig(int entityId, String name) implements CustomPacketPayload {
        public static final Type<SaveConfig> TYPE = new Type<>(KekemonTrainers.id("save_config"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SaveConfig> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, SaveConfig::entityId,
                ByteBufCodecs.STRING_UTF8, SaveConfig::name,
                SaveConfig::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void register() {
        PayloadTypeRegistry.playS2C().register(OpenConfig.TYPE, OpenConfig.CODEC);
        PayloadTypeRegistry.playC2S().register(SaveConfig.TYPE, SaveConfig.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(SaveConfig.TYPE, (payload, context) -> {
            var player = context.player();
            // El servidor vuelve a comprobar permisos y distancia
            if (!KekemonTrainers.canEdit(player)) return;
            if (!(player.level().getEntity(payload.entityId()) instanceof TrainerEntity npc)) return;
            if (player.distanceToSqr(npc) > 64 * 64) return;
            String name = payload.name().strip();
            if (name.isEmpty() || name.length() > MAX_NAME) return;
            npc.setCustomName(Component.literal(name));
        });
    }
}
