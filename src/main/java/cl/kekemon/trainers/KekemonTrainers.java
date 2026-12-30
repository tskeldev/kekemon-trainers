package cl.kekemon.trainers;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

public final class KekemonTrainers implements ModInitializer {
    @Override
    public void onInitialize() {
        // /kekemon forma Raichu-Alola
        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> dispatcher.register(
                Commands.literal("kekemon").then(Commands.literal("forma")
                        .then(Commands.argument("nombre", StringArgumentType.greedyString()).executes(context -> {
                            String name = StringArgumentType.getString(context, "nombre");
                            var found = CobblemonCatalog.build().find(name);
                            String message = found
                                    .map(e -> name + " -> especie " + e.species() + ", forma "
                                            + (e.form() == null ? "base" : e.form()) + ", aspectos " + e.aspects())
                                    .orElse("No reconozco: " + name);
                            context.getSource().sendSuccess(() -> Component.literal(message), false);
                            return found.isPresent() ? 1 : 0;
                        })))));
    }
}
