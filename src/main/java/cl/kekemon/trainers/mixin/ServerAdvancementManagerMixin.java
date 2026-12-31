package cl.kekemon.trainers.mixin;

import cl.kekemon.trainers.Achievements;
import com.google.gson.JsonElement;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.ServerAdvancementManager;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/** Tras cargar los logros del juego (también con /reload) se vuelven a añadir los del mod. */
@Mixin(ServerAdvancementManager.class)
public class ServerAdvancementManagerMixin {
    @Inject(method = "apply(Ljava/util/Map;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V",
            at = @At("TAIL"))
    private void kekemon$addAchievements(Map<ResourceLocation, JsonElement> json, ResourceManager resources,
                                         ProfilerFiller profiler, CallbackInfo info) {
        Achievements.inject((ServerAdvancementManager) (Object) this);
    }
}
