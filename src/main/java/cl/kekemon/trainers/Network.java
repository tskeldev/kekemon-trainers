package cl.kekemon.trainers;

import cl.kekemon.trainers.battle.Rewards;
import cl.kekemon.trainers.battle.TeamBuilder;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

public final class Network {
    public static final int MAX_NAME = 48;
    public static final int MAX_SKIN = 30000;
    private static final Pattern PASTE_URL = Pattern.compile("https?://pokepast\\.es/([0-9a-fA-F]{8,32})(/raw)?/?");

    /** Servidor -> cliente: abrir el menú. */
    public record OpenConfig(int entityId, String name, CompoundTag settings) implements CustomPacketPayload {
        public static final Type<OpenConfig> TYPE = new Type<>(KekemonTrainers.id("open_config"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenConfig> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, OpenConfig::entityId,
                ByteBufCodecs.STRING_UTF8, OpenConfig::name,
                ByteBufCodecs.COMPOUND_TAG, OpenConfig::settings,
                OpenConfig::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Cliente -> servidor: guardar. */
    public record SaveConfig(int entityId, String name, CompoundTag settings) implements CustomPacketPayload {
        public static final Type<SaveConfig> TYPE = new Type<>(KekemonTrainers.id("save_config"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SaveConfig> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, SaveConfig::entityId,
                ByteBufCodecs.STRING_UTF8, SaveConfig::name,
                ByteBufCodecs.COMPOUND_TAG, SaveConfig::settings,
                SaveConfig::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Servidor -> cliente: empezar (o detener, si va vacío) la música del combate. */
    public record Music(String source) implements CustomPacketPayload {
        public static final Type<Music> TYPE = new Type<>(KekemonTrainers.id("music"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Music> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Music::source, Music::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** En ambos sentidos: la imagen PNG de la skin. */
    public record Skin(UUID npc, boolean slim, byte[] png) implements CustomPacketPayload {
        public static final Type<Skin> TYPE = new Type<>(KekemonTrainers.id("skin"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Skin> CODEC = StreamCodec.of(
                (buf, v) -> {
                    buf.writeUUID(v.npc());
                    buf.writeBoolean(v.slim());
                    buf.writeByteArray(v.png());
                },
                buf -> new Skin(buf.readUUID(), buf.readBoolean(), buf.readByteArray(MAX_SKIN)));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Cliente -> servidor: skin nueva para un NPC. */
    public record UploadSkin(int entityId, byte[] png) implements CustomPacketPayload {
        public static final Type<UploadSkin> TYPE = new Type<>(KekemonTrainers.id("upload_skin"));
        public static final StreamCodec<RegistryFriendlyByteBuf, UploadSkin> CODEC = StreamCodec.of(
                (buf, v) -> {
                    buf.writeVarInt(v.entityId());
                    buf.writeByteArray(v.png());
                },
                buf -> new UploadSkin(buf.readVarInt(), buf.readByteArray(MAX_SKIN)));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void open(ServerPlayer player, TrainerEntity npc) {
        ServerPlayNetworking.send(player, new OpenConfig(npc.getId(), npc.getName().getString(), npc.config.writeSettings()));
    }

    static void register() {
        PayloadTypeRegistry.playS2C().register(OpenConfig.TYPE, OpenConfig.CODEC);
        PayloadTypeRegistry.playS2C().register(Skin.TYPE, Skin.CODEC);
        PayloadTypeRegistry.playS2C().register(Music.TYPE, Music.CODEC);
        PayloadTypeRegistry.playC2S().register(SaveConfig.TYPE, SaveConfig.CODEC);
        PayloadTypeRegistry.playC2S().register(UploadSkin.TYPE, UploadSkin.CODEC);

        EntityTrackingEvents.START_TRACKING.register((entity, player) -> {
            if (entity instanceof TrainerEntity npc) sendSkin(player, npc);
        });
        ServerPlayNetworking.registerGlobalReceiver(SaveConfig.TYPE, (payload, context) -> {
            var player = context.player();
            var npc = editable(player, payload.entityId());
            if (npc != null) save(player, npc, payload.name().strip(), payload.settings());
        });
        ServerPlayNetworking.registerGlobalReceiver(UploadSkin.TYPE, (payload, context) -> {
            var npc = editable(context.player(), payload.entityId());
            if (npc == null || !isSkin(payload.png())) return;
            npc.config.skin = payload.png();
            PlayerLookup.tracking(npc).forEach(p -> sendSkin(p, npc));
            tell(context.player(), "Skin actualizada");
        });
    }

    private static void sendSkin(ServerPlayer player, TrainerEntity npc) {
        ServerPlayNetworking.send(player, new Skin(npc.getUUID(), npc.config.slim, npc.config.skin));
    }

    /** PNG de 64x64 (se lee la cabecera, sin decodificar). */
    public static boolean isSkin(byte[] b) {
        return b.length > 24 && b.length <= MAX_SKIN && b[1] == 'P' && b[2] == 'N' && b[3] == 'G'
                && b[16] == 0 && b[17] == 0 && b[18] == 0 && b[19] == 64
                && b[20] == 0 && b[21] == 0 && b[22] == 0 && b[23] == 64;
    }

    private static void tell(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal(text));
    }

    private static TrainerEntity editable(ServerPlayer player, int entityId) {
        // El servidor vuelve a comprobar permisos y distancia
        if (!KekemonTrainers.canEdit(player)) return null;
        if (!(player.level().getEntity(entityId) instanceof TrainerEntity npc)) return null;
        return player.distanceToSqr(npc) > 64 * 64 ? null : npc;
    }

    private static void save(ServerPlayer player, TrainerEntity npc, String name, CompoundTag settings) {
        String team = settings.getString("team").strip();
        var url = PASTE_URL.matcher(team);
        if (url.matches()) {
            // Enlace de Pokepaste: se descarga solo desde pokepast.es
            tell(player, "Descargando el Pokepaste...");
            var request = HttpRequest.newBuilder(URI.create("https://pokepast.es/" + url.group(1) + "/raw"))
                    .timeout(Duration.ofSeconds(10)).build();
            var server = player.getServer();
            HttpClient.newHttpClient().sendAsync(request, HttpResponse.BodyHandlers.ofString())
                    .whenComplete((response, error) -> server.execute(() -> {
                        if (error != null || response.statusCode() != 200 || response.body().length() > 8000) {
                            tell(player, "No se pudo descargar el Pokepaste. No se guardó nada");
                            return;
                        }
                        settings.putString("team", response.body().replace("\r", "").strip());
                        save(player, npc, name, settings);
                    }));
            return;
        }

        List<String> errors = new ArrayList<>();
        String rewards = settings.getString("rewards");
        if (!team.isEmpty()) errors.addAll(TeamBuilder.build(team).errors());
        errors.addAll(Rewards.validate(rewards));
        String model = settings.getString("raidModel").strip();
        if (settings.getBoolean("raid") && !model.isEmpty()) errors.addAll(TeamBuilder.build(model).errors());
        // Los comandos se ejecutan con permisos del servidor: solo operadores pueden cambiarlos
        if (!rewards.equals(npc.config.rewards) && rewards.lines().anyMatch(l -> l.strip().startsWith("/"))
                && !player.hasPermissions(2)) {
            errors.add("Solo un operador puede poner comandos como recompensa");
        }
        if (!Achievements.validIcon(settings.getString("achIcon"))) {
            errors.add("Ícono de logro no válido: " + settings.getString("achIcon"));
        }
        if (name.isEmpty() || name.length() > MAX_NAME) errors.add("Nombre vacío o demasiado largo");
        if (!errors.isEmpty()) {
            tell(player, "No se guardó nada. Corrige esto:");
            errors.forEach(e -> tell(player, " - " + e));
            return;
        }
        npc.config.readSettings(settings);
        npc.setCustomName(Component.literal(name));
        Achievements.define(player.getServer(), npc.config);
        PlayerLookup.tracking(npc).forEach(p -> sendSkin(p, npc));
        tell(player, "Entrenador guardado");
        if (!team.isEmpty()) {
            var missing = TeamBuilder.missingModels(TeamBuilder.build(team).pokemon());
            if (!missing.isEmpty()) {
                tell(player, "Aviso: Cobblemon no trae modelo para " + String.join(", ", missing)
                        + ". Sin un addon de modelos se verán como sustituto");
            }
        }
    }
}
