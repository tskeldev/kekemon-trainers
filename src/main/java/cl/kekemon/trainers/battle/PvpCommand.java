package cl.kekemon.trainers.battle;

import com.cobblemon.mod.common.battles.BattleFormat;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.BattleSide;
import com.cobblemon.mod.common.battles.ErroredBattleStart;
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.util.PlayerExtensionsKt;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/** /pokebattle: reta a cualquier jugador, esté donde esté, con copias a nivel 50 y curadas. */
public final class PvpCommand {
    /** El dato de cada invitación es si es VGC. */
    private static final Invites<Boolean> INVITES = new Invites<>();

    public static void register() {
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> INVITES.clear());
        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> dispatcher.register(
                Commands.literal("pokebattle")
                        .then(Commands.literal("invite")
                                .then(Commands.argument("modo", StringArgumentType.word())
                                        .suggests((context, builder) -> {
                                            builder.suggest("singles");
                                            builder.suggest("vgc");
                                            return builder.buildFuture();
                                        })
                                        .then(Commands.argument("jugador", EntityArgument.player())
                                                .executes(PvpCommand::invite))))
                        .then(Commands.literal("accept").executes(context -> accept(context, null))
                                .then(Commands.argument("jugador", EntityArgument.player())
                                        .executes(context -> accept(context,
                                                EntityArgument.getPlayer(context, "jugador")))))
                        .then(Commands.literal("deny").executes(context -> deny(context, null))
                                .then(Commands.argument("jugador", EntityArgument.player())
                                        .executes(context -> deny(context,
                                                EntityArgument.getPlayer(context, "jugador")))))));
    }

    private static void tell(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal(text));
    }

    private static String name(ServerPlayer player) {
        return player.getGameProfile().getName();
    }

    private static int invite(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer from = context.getSource().getPlayerOrException();
        ServerPlayer to = EntityArgument.getPlayer(context, "jugador");
        String mode = StringArgumentType.getString(context, "modo").toLowerCase(java.util.Locale.ROOT);
        if (!mode.equals("singles") && !mode.equals("vgc")) {
            tell(from, "Modo no válido: usa singles o vgc");
            return 0;
        }
        if (from == to) {
            tell(from, "No puedes retarte a ti mismo");
            return 0;
        }
        INVITES.add(to.getUUID(), from.getUUID(), mode.equals("vgc"));
        String label = mode.equals("vgc") ? "VGC (dobles)" : "Singles";
        tell(from, "Invitación enviada a " + name(to) + " (" + label + ", nivel 50)");
        to.sendSystemMessage(Component.literal(name(from) + " te reta a un combate " + label + " a nivel 50 ")
                .append(button("[Aceptar]", "/pokebattle accept " + name(from), ChatFormatting.GREEN))
                .append(" ")
                .append(button("[Rechazar]", "/pokebattle deny " + name(from), ChatFormatting.RED)));
        return 1;
    }

    static MutableComponent button(String text, String command, ChatFormatting color) {
        return Component.literal(text).withStyle(style -> style.withColor(color)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command)));
    }

    private static int deny(CommandContext<CommandSourceStack> context, ServerPlayer chosen)
            throws CommandSyntaxException {
        ServerPlayer to = context.getSource().getPlayerOrException();
        var invite = INVITES.take(to.getUUID(), chosen == null ? null : chosen.getUUID());
        if (invite == null) {
            tell(to, "No tienes invitaciones pendientes");
            return 0;
        }
        tell(to, "Invitación rechazada");
        ServerPlayer from = to.getServer().getPlayerList().getPlayer(invite.from());
        if (from != null) tell(from, name(to) + " rechazó tu invitación");
        return 1;
    }

    private static int accept(CommandContext<CommandSourceStack> context, ServerPlayer chosen)
            throws CommandSyntaxException {
        ServerPlayer to = context.getSource().getPlayerOrException();
        var invite = INVITES.take(to.getUUID(), chosen == null ? null : chosen.getUUID());
        if (invite == null) {
            tell(to, "No tienes invitaciones vigentes");
            return 0;
        }
        ServerPlayer from = to.getServer().getPlayerList().getPlayer(invite.from());
        if (from == null) {
            tell(to, "El jugador que te invitó ya no está conectado");
            return 0;
        }
        if (PlayerExtensionsKt.isInBattle(from) || PlayerExtensionsKt.isInBattle(to)) {
            tell(to, "Uno de los dos ya está en un combate");
            return 0;
        }
        int needed = invite.data() ? 2 : 1;
        List<BattlePokemon> first = copies(from);
        List<BattlePokemon> second = copies(to);
        if (first.size() < needed || second.size() < needed) {
            String text = "Ambos necesitan al menos " + needed + " Pokémon en el equipo";
            tell(from, text);
            tell(to, text);
            return 0;
        }
        BattleFormat format = invite.data()
                ? BattleFormat.Companion.getGEN_9_DOUBLES()
                : BattleFormat.Companion.getGEN_9_SINGLES();
        var result = BattleRegistry.startBattle(format,
                new BattleSide(new PlayerBattleActor(from.getUUID(), first)),
                new BattleSide(new PlayerBattleActor(to.getUUID(), second)), false);
        if (result instanceof ErroredBattleStart error) {
            error.sendTo(from, message -> message);
            error.sendTo(to, message -> message);
            return 0;
        }
        return 1;
    }

    /** Copias a nivel 50 y curadas: los Pokémon originales no cambian. */
    private static List<BattlePokemon> copies(ServerPlayer player) {
        List<BattlePokemon> team = new ArrayList<>();
        var party = PlayerExtensionsKt.party(player);
        for (int i = 0; i < 6; i++) {
            Pokemon pokemon = party.get(i);
            if (pokemon == null) continue;
            BattlePokemon copy = BattlePokemon.Companion.safeCopyOf(pokemon);
            copy.getEffectedPokemon().setLevel(50);
            copy.getEffectedPokemon().heal();
            team.add(copy);
        }
        return team;
    }
}
