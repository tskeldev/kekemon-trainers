package cl.kekemon.trainers;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;
import java.util.UUID;

/** Mensajes del menú para elegir 3 Pokémon antes de un combate 2 contra 2. */
public final class TeamPickNet {
    /** Servidor -> cliente: nombres de los 6 huecos del equipo (vacío si no hay Pokémon). */
    public record Open(UUID session, List<Component> names) implements CustomPacketPayload {
        public static final Type<Open> TYPE = new Type<>(KekemonTrainers.id("pick_open"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Open> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Open::session,
                ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list(6)), Open::names,
                Open::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Cliente -> servidor: huecos elegidos. Lista vacía = cancelar. */
    public record Picked(UUID session, List<Integer> slots) implements CustomPacketPayload {
        public static final Type<Picked> TYPE = new Type<>(KekemonTrainers.id("pick_done"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Picked> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Picked::session,
                ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(6)), Picked::slots,
                Picked::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register() {
        PayloadTypeRegistry.playS2C().register(Open.TYPE, Open.CODEC);
        PayloadTypeRegistry.playC2S().register(Picked.TYPE, Picked.CODEC);
    }
}
