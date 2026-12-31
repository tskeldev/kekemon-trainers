package cl.kekemon.trainers.battle;

import cl.kekemon.trainers.TeamPickNet;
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
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** /pokebattleteam: equipos de dos jugadores y combates 2 contra 2 a nivel 50. */
public final class TeamBattleCommand {
    /** challenge = false: unirse a un equipo; true: reto entre equipos. */
    private static final Invites<Boolean> INVITES = new Invites<>();
    private static final Map<UUID, UUID> PARTNER = new HashMap<>();

    private static final class Picking {
        /** Primero la pareja que reta (0 y 1), después la retada (2 y 3). */
        List<UUID> players;
        final Map<UUID, List<Integer>> picks = new HashMap<>();
        long expires;
    }

    private static final Map<UUID, Picking> PICKING = new HashMap<>();

    public static void register() {
        TeamPickNet.register();
        ServerPlayNetworking.registerGlobalReceiver(TeamPickNet.Picked.TYPE,
                (payload, context) -> picked(context.player(), payload));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            INVITES.clear();
            PARTNER.clear();
            PICKING.clear();
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID id = handler.getPlayer().getUUID();
            dissolve(server, id);
            PICKING.entrySet().removeIf(e -> {
                if (!e.getValue().players.contains(id)) return false;
                tellAll(server, e.getValue().players, "Combate cancelado: un jugador se desconectó");
                return true;
            });
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> PICKING.values().removeIf(picking -> {
            if (picking.expires > System.currentTimeMillis()) return false;
            tellAll(server, picking.players, "Combate cancelado: se acabó el tiempo para elegir");
            return true;
        }));
        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> dispatcher.register(
                Commands.literal("pokebattleteam")
                        .then(Commands.literal("invite")
                                .then(Commands.argument("jugador", EntityArgument.player())
                                        .executes(TeamBattleCommand::invite)))
                        .then(Commands.literal("accept").executes(context -> answer(context, null, true))
                                .then(Commands.argument("jugador", EntityArgument.player())
                                        .executes(context -> answer(context,
                                                EntityArgument.getPlayer(context, "jugador"), true))))
                        .then(Commands.literal("deny").executes(context -> answer(context, null, false))
                                .then(Commands.argument("jugador", EntityArgument.player())
                                        .executes(context -> answer(context,
                                                EntityArgument.getPlayer(context, "jugador"), false))))
                        .then(Commands.literal("leave").executes(context -> {
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            if (!PARTNER.containsKey(player.getUUID())) tell(player, "No estás en un equipo");
                            dissolve(player.getServer(), player.getUUID());
                            return 1;
                        }))
                        // El modo da igual: siempre es VGC a nivel 50
                        .then(Commands.argument("modo", StringArgumentType.word())
                                .suggests((context, builder) -> builder.suggest("vgc").buildFuture())
                                .then(Commands.argument("jugador", EntityArgument.player())
                                        .executes(TeamBattleCommand::challenge)))));
    }

    private static void tell(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal(text));
    }

    private static void tellAll(MinecraftServer server, List<UUID> players, String text) {
        for (UUID id : players) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) tell(player, text);
        }
    }

    private static String name(ServerPlayer player) {
        return player.getGameProfile().getName();
    }

    private static void dissolve(MinecraftServer server, UUID id) {
        UUID partner = PARTNER.remove(id);
        if (partner == null) return;
        PARTNER.remove(partner);
        tellAll(server, List.of(id, partner), "El equipo se disolvió");
    }

    private static void ask(ServerPlayer from, ServerPlayer to, boolean challenge, String text) {
        INVITES.add(to.getUUID(), from.getUUID(), challenge);
        to.sendSystemMessage(Component.literal(text + " ")
                .append(PvpCommand.button("[Aceptar]", "/pokebattleteam accept " + name(from), ChatFormatting.GREEN))
                .append(" ")
                .append(PvpCommand.button("[Rechazar]", "/pokebattleteam deny " + name(from), ChatFormatting.RED)));
    }

    private static int invite(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer from = context.getSource().getPlayerOrException();
        ServerPlayer to = EntityArgument.getPlayer(context, "jugador");
        if (from == to) { tell(from, "No puedes invitarte a ti mismo"); return 0; }
        if (PARTNER.containsKey(from.getUUID())) {
            tell(from, "Ya tienes compañero. Usa /pokebattleteam leave para salir");
            return 0;
        }
        if (PARTNER.containsKey(to.getUUID())) { tell(from, name(to) + " ya está en un equipo"); return 0; }
        ask(from, to, false, name(from) + " te invita a su equipo");
        tell(from, "Invitación enviada a " + name(to));
        return 1;
    }

    private static int challenge(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer from = context.getSource().getPlayerOrException();
        ServerPlayer to = EntityArgument.getPlayer(context, "jugador");
        UUID mine = PARTNER.get(from.getUUID());
        UUID theirs = PARTNER.get(to.getUUID());
        if (mine == null) { tell(from, "Primero forma equipo con /pokebattleteam invite <jugador>"); return 0; }
        if (theirs == null) { tell(from, name(to) + " no está en un equipo"); return 0; }
        if (mine.equals(to.getUUID())) { tell(from, "Ese jugador es tu compañero"); return 0; }
        ask(from, to, true, "El equipo de " + name(from) + " reta al tuyo a un 2 contra 2 (VGC, nivel 50)");
        tell(from, "Reto enviado al equipo de " + name(to));
        return 1;
    }

    private static int answer(CommandContext<CommandSourceStack> context, ServerPlayer chosen, boolean yes)
            throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        var invite = INVITES.take(player.getUUID(), chosen == null ? null : chosen.getUUID());
        if (invite == null) { tell(player, "No tienes invitaciones vigentes"); return 0; }
        MinecraftServer server = player.getServer();
        ServerPlayer from = server.getPlayerList().getPlayer(invite.from());
        if (from == null) { tell(player, "Ese jugador ya no está conectado"); return 0; }
        if (!yes) {
            tell(player, "Invitación rechazada");
            tell(from, name(player) + " rechazó tu invitación");
            return 1;
        }
        if (!invite.data()) {
            if (PARTNER.containsKey(player.getUUID()) || PARTNER.containsKey(from.getUUID())) {
                tell(player, "Uno de los dos ya está en un equipo");
                return 0;
            }
            PARTNER.put(player.getUUID(), from.getUUID());
            PARTNER.put(from.getUUID(), player.getUUID());
            tellAll(server, List.of(player.getUUID(), from.getUUID()),
                    "Equipo formado: " + name(from) + " y " + name(player));
            return 1;
        }

        UUID mine = PARTNER.get(player.getUUID());
        UUID theirs = PARTNER.get(from.getUUID());
        if (mine == null || theirs == null || mine.equals(from.getUUID())) {
            tell(player, "Los equipos cambiaron: que vuelvan a retar");
            return 0;
        }
        Picking picking = new Picking();
        picking.players = List.of(from.getUUID(), theirs, player.getUUID(), mine);
        picking.expires = System.currentTimeMillis() + 90_000;
        for (UUID id : picking.players) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p == null || PlayerExtensionsKt.isInBattle(p) || PlayerExtensionsKt.party(p).occupied() == 0
                    || PICKING.values().stream().anyMatch(other -> other.players.contains(id))) {
                tellAll(server, picking.players, "No se puede empezar: alguien no está disponible o no tiene Pokémon");
                return 0;
            }
        }
        UUID session = UUID.randomUUID();
        PICKING.put(session, picking);
        for (UUID id : picking.players) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            var party = PlayerExtensionsKt.party(p);
            List<Component> names = new ArrayList<>();
            for (int i = 0; i < 6; i++) {
                Pokemon pokemon = party.get(i);
                if (pokemon == null) {
                    names.add(Component.empty());
                    continue;
                }
                Component nickname = pokemon.getNickname();
                names.add(nickname != null ? nickname : pokemon.getSpecies().getTranslatedName());
            }
            ServerPlayNetworking.send(p, new TeamPickNet.Open(session, names));
        }
        return 1;
    }

    private static void picked(ServerPlayer player, TeamPickNet.Picked payload) {
        Picking picking = PICKING.get(payload.session());
        if (picking == null || !picking.players.contains(player.getUUID())) return;
        MinecraftServer server = player.getServer();
        if (payload.slots().isEmpty()) {
            PICKING.remove(payload.session());
            tellAll(server, picking.players, name(player) + " canceló el combate");
            return;
        }
        if (!valid(player, payload.slots())) {
            PICKING.remove(payload.session());
            tellAll(server, picking.players, "Combate cancelado: selección no válida de " + name(player));
            return;
        }
        picking.picks.put(player.getUUID(), payload.slots());
        if (picking.picks.size() < picking.players.size()) {
            tell(player, "Listo. Esperando a los demás...");
            return;
        }
        PICKING.remove(payload.session());
        start(server, picking);
    }

    private static boolean valid(ServerPlayer player, List<Integer> slots) {
        var party = PlayerExtensionsKt.party(player);
        if (slots.size() != Math.min(3, party.occupied()) || slots.stream().distinct().count() != slots.size()) {
            return false;
        }
        return slots.stream().allMatch(i -> i >= 0 && i < 6 && party.get((int) i) != null);
    }

    private static void start(MinecraftServer server, Picking picking) {
        List<PlayerBattleActor> actors = new ArrayList<>();
        for (UUID id : picking.players) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null || PlayerExtensionsKt.isInBattle(player) || !valid(player, picking.picks.get(id))) {
                tellAll(server, picking.players, "Combate cancelado: alguien ya no está disponible");
                return;
            }
            var party = PlayerExtensionsKt.party(player);
            List<BattlePokemon> team = new ArrayList<>();
            for (int slot : picking.picks.get(id)) {
                // Copias a nivel 50 y curadas: los originales no cambian
                BattlePokemon copy = BattlePokemon.Companion.safeCopyOf(party.get(slot));
                copy.getEffectedPokemon().setLevel(50);
                copy.getEffectedPokemon().heal();
                team.add(copy);
            }
            actors.add(new PlayerBattleActor(id, team));
        }
        var result = BattleRegistry.startBattle(BattleFormat.Companion.getGEN_9_MULTI(),
                new BattleSide(actors.get(0), actors.get(1)), new BattleSide(actors.get(2), actors.get(3)), false);
        if (result instanceof ErroredBattleStart error) {
            for (UUID id : picking.players) {
                ServerPlayer player = server.getPlayerList().getPlayer(id);
                if (player != null) error.sendTo(player, message -> message);
            }
        }
    }
}
