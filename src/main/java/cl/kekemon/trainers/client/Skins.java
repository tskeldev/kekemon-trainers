package cl.kekemon.trainers.client;

import cl.kekemon.trainers.KekemonTrainers;
import cl.kekemon.trainers.Network;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

final class Skins {
    record Loaded(ResourceLocation texture, boolean slim) {}

    private static final ResourceLocation STEVE =
            ResourceLocation.withDefaultNamespace("textures/entity/player/wide/steve.png");
    private static final Map<UUID, Loaded> SKINS = new HashMap<>();

    static Loaded get(UUID npc) {
        return SKINS.getOrDefault(npc, new Loaded(STEVE, false));
    }

    static void accept(Network.Skin skin) {
        ResourceLocation texture = STEVE;
        if (Network.isSkin(skin.png())) {
            try {
                ResourceLocation id = KekemonTrainers.id("skin/" + skin.npc());
                Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(NativeImage.read(skin.png())));
                texture = id;
            } catch (IOException ignored) {
                // Imagen dañada: se muestra la skin por defecto
            }
        }
        SKINS.put(skin.npc(), new Loaded(texture, skin.slim()));
    }
}
