package cl.kekemon.trainers;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;

/** Un solo ítem con tres modos. El modo también decide el color del modelo. */
public class ConfigCubeItem extends Item {
    public enum Mode { MOVER, ELIMINAR, CONFIGURAR, COPIAR }

    public ConfigCubeItem(Properties properties) { super(properties); }

    public static Mode mode(ItemStack stack) {
        var data = stack.get(DataComponents.CUSTOM_MODEL_DATA);
        int i = data == null ? 0 : data.value();
        return Mode.values()[Math.floorMod(i, Mode.values().length)];
    }

    public static Mode cycle(ItemStack stack) {
        int next = (mode(stack).ordinal() + 1) % Mode.values().length;
        stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(next));
        return Mode.values()[next];
    }

    @Override
    public Component getName(ItemStack stack) {
        return Component.translatable("item.kekemon_trainers.config_cube." + mode(stack).name().toLowerCase(java.util.Locale.ROOT));
    }
}
