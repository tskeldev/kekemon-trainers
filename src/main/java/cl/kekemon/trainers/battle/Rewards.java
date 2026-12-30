package cl.kekemon.trainers.battle;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Una línea por premio: "cobblemon:rare_candy 3" o un comando "/... {jugador}". */
public final class Rewards {
    public static List<String> validate(String text) {
        List<String> errors = new ArrayList<>();
        for (String line : lines(text)) {
            if (!line.startsWith("/") && parse(line) == null) errors.add("Recompensa no válida: " + line);
        }
        return errors;
    }

    public static void give(ServerPlayer player, String text) {
        var server = player.getServer();
        for (String line : lines(text)) {
            if (line.startsWith("/")) {
                server.getCommands().performPrefixedCommand(
                        server.createCommandSourceStack().withSuppressedOutput(),
                        line.substring(1).replace("{jugador}", player.getGameProfile().getName()));
                continue;
            }
            ItemStack stack = parse(line);
            if (stack == null) continue;
            int left = stack.getCount();
            while (left > 0) {
                int n = Math.min(left, stack.getMaxStackSize());
                player.getInventory().placeItemBackInInventory(stack.copyWithCount(n));
                left -= n;
            }
        }
    }

    private static List<String> lines(String text) {
        return text.lines().map(String::strip).filter(l -> !l.isEmpty()).toList();
    }

    private static ItemStack parse(String line) {
        String[] parts = line.split("\\s+");
        if (parts.length > 2) return null;
        ResourceLocation id = ResourceLocation.tryParse(parts[0]);
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) return null;
        int count = 1;
        if (parts.length == 2) {
            if (!parts[1].matches("\\d{1,4}")) return null;
            count = Integer.parseInt(parts[1]);
        }
        if (count < 1) return null;
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(id));
        stack.setCount(count);
        return stack;
    }
}
