package cl.kekemon.trainers.client;

import cl.kekemon.trainers.KekemonTrainers;
import net.fabricmc.fabric.api.client.sound.v1.FabricSoundInstance;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.JOrbisAudioStream;
import net.minecraft.client.sounds.LoopingAudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;

/** Música del combate: id de sonido, enlace directo .ogg o archivo en config/kekemon_music. */
final class BattleMusic {
    private static final int MAX_BYTES = 20 * 1024 * 1024;
    private static SoundInstance playing;
    /** Cambia con cada orden, para ignorar descargas que terminan tarde. */
    private static int request;

    static void tick(Minecraft client) {
        // La música normal del juego no debe sonar encima
        if (playing != null) client.getMusicManager().stopPlaying();
    }

    static void stop() {
        request++;
        if (playing != null) Minecraft.getInstance().getSoundManager().stop(playing);
        playing = null;
    }

    static void play(String source) {
        stop();
        String value = source.strip().replace("\"", "");
        if (value.isEmpty()) return;
        int mine = request;
        if (value.startsWith("http://") || value.startsWith("https://")) {
            CompletableFuture.supplyAsync(() -> download(value)).whenComplete((bytes, error) ->
                    Minecraft.getInstance().execute(() -> {
                        if (mine != request) return;
                        if (error != null || !isOgg(bytes)) warn("el enlace no entrega un archivo .ogg");
                        else start(new FileMusic(() -> new java.io.ByteArrayInputStream(bytes)));
                    }));
        } else if (value.toLowerCase(java.util.Locale.ROOT).endsWith(".ogg")) {
            Path file = FabricLoader.getInstance().getConfigDir().resolve("kekemon_music").resolve(value);
            if (!Files.isRegularFile(file)) warn("no existe " + file);
            else start(new FileMusic(() -> Files.newInputStream(file)));
        } else {
            ResourceLocation id = ResourceLocation.tryParse(value);
            if (id == null || Minecraft.getInstance().getSoundManager().getSoundEvent(id) == null) {
                warn("no existe el sonido " + value);
                return;
            }
            start(new SimpleSoundInstance(id, SoundSource.RECORDS, 1.0F, 1.0F, SoundInstance.createUnseededRandom(),
                    true, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true));
        }
    }

    private static void start(SoundInstance sound) {
        var client = Minecraft.getInstance();
        client.getMusicManager().stopPlaying();
        playing = sound;
        client.getSoundManager().play(sound);
    }

    private static void warn(String reason) {
        var player = Minecraft.getInstance().player;
        if (player != null) player.displayClientMessage(Component.literal("Música del combate: " + reason), false);
    }

    private static boolean isOgg(byte[] b) {
        return b != null && b.length > 4 && b.length <= MAX_BYTES
                && b[0] == 'O' && b[1] == 'g' && b[2] == 'g' && b[3] == 'S';
    }

    private static byte[] download(String url) {
        try {
            var client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build();
            var request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30)).build();
            try (InputStream in = client.send(request, HttpResponse.BodyHandlers.ofInputStream()).body()) {
                return in.readNBytes(MAX_BYTES + 1);
            }
        } catch (IOException | InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private interface Source {
        InputStream open() throws IOException;
    }

    private static final class FileMusic extends AbstractSoundInstance implements FabricSoundInstance {
        private final Source source;

        FileMusic(Source source) {
            super(KekemonTrainers.id("battle_music"), SoundSource.RECORDS, SoundInstance.createUnseededRandom());
            this.source = source;
            this.relative = true;
            this.attenuation = SoundInstance.Attenuation.NONE;
        }

        @Override
        public CompletableFuture<AudioStream> getAudioStream(SoundBufferLibrary loader, ResourceLocation id,
                                                             boolean repeatInstantly) {
            return CompletableFuture.supplyAsync(() -> {
                try {
                    // Se repite hasta que termine el combate
                    return new LoopingAudioStream(JOrbisAudioStream::new, new BufferedInputStream(source.open()));
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            });
        }
    }
}
