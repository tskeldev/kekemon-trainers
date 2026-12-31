package cl.kekemon.trainers.mixin;

import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementTree;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.ServerAdvancementManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

@Mixin(ServerAdvancementManager.class)
public interface ServerAdvancementManagerAccessor {
    @Accessor("advancements")
    Map<ResourceLocation, AdvancementHolder> kekemon$getAdvancements();

    @Mutable
    @Accessor("advancements")
    void kekemon$setAdvancements(Map<ResourceLocation, AdvancementHolder> advancements);

    @Accessor("tree")
    AdvancementTree kekemon$getTree();
}
