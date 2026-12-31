package cl.kekemon.trainers;

import cl.kekemon.trainers.battle.TeamBuilder;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.util.PlayerExtensionsKt;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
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

/** /pokegivepaste [jugador] <link>: entrega el equipo de un Pokepaste o de un link de Showdown. */
final class GivePasteCommand {
    private static final Pattern POKEPASTE =
            Pattern.compile("https?://pokepast\\.es/([0-9a-fA-F]{8,32})(/raw)?/?");
    /** psim.us/t/ID o ID-CLAVE (equipos privados). */
    private static final Pattern SHOWDOWN = Pattern.compile(
            "https?://(?:psim\\.us/t|teams\\.pokemonshowdown\\.com/view)/(\\d+)(?:-([a-z0-9]+))?/?");

    static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> dispatcher.register(
                Commands.literal("pokegivepaste").requires(source -> source.hasPermission(2))
                        // La rama con jugador va primero: el link, al ser texto libre, también
                        // se tragaba "jugador link" si se probaba antes
                        .then(Commands.argument("jugador", EntityArgument.player())
                                .then(Commands.argument("link", StringArgumentType.greedyString()).executes(context ->
                                        run(context.getSource(), EntityArgument.getPlayer(context, "jugador"),
                                                StringArgumentType.getString(context, "link")))))
                        .then(Commands.argument("link", StringArgumentType.greedyString()).executes(context ->
                                run(context.getSource(), context.getSource().getPlayerOrException(),
                                        StringArgumentType.getString(context, "link"))))));
    }

    private static void fail(CommandSourceStack source, String text) {
        source.sendFailure(Component.literal(text));
    }

    private static int run(CommandSourceStack source, ServerPlayer target, String link) {
        link = link.strip();
        var paste = POKEPASTE.matcher(link);
        var showdown = SHOWDOWN.matcher(link);
        String url;
        boolean isShowdown = showdown.matches();
        if (isShowdown) {
            String password = showdown.group(2) == null ? "" : "&password=" + showdown.group(2);
            url = "https://teams.pokemonshowdown.com/api/getteam?teamid=" + showdown.group(1) + password
                    + "&raw=1&full=1";
        } else if (paste.matches()) {
            url = "https://pokepast.es/" + paste.group(1) + "/raw";
        } else {
            fail(source, "Link no válido. Usa uno de pokepast.es o de psim.us/t/");
            return 0;
        }

        source.sendSuccess(() -> Component.literal("Descargando el equipo..."), false);
        var server = source.getServer();
        UUID id = target.getUUID();
        var request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10))
                .header("User-Agent", "kekemon-trainers").build();
        HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build()
                .sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .whenComplete((response, error) -> server.execute(() -> {
                    ServerPlayer player = server.getPlayerList().getPlayer(id);
                    if (player == null) return;
                    if (error != null || response.statusCode() != 200 || response.body().length() > 20000) {
                        fail(source, "No se pudo descargar el equipo");
                        return;
                    }
                    String text = response.body();
                    if (isShowdown) text = fromShowdown(text);
                    if (text == null) {
                        fail(source, "Showdown no entregó el equipo: revisa que el link esté completo");
                        return;
                    }
                    give(source, player, text.replace("\r", "").strip());
                }));
        return 1;
    }

    /** La respuesta es "]" seguido de JSON, con el equipo en "team". */
    private static String fromShowdown(String body) {
        try {
            JsonObject data = JsonParser.parseString(body.startsWith("]") ? body.substring(1) : body)
                    .getAsJsonObject();
            var team = data.get("team");
            if (team == null || team.isJsonNull()) return null;
            String text = team.getAsString();
            // Normalmente llega como texto de Showdown; si no, viene comprimido en una línea
            return text.strip().contains("\n") || !text.contains("|") ? text : unpack(text);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Formato comprimido: apodo|especie|objeto|habilidad|movs|naturaleza|evs|género|ivs|shiny|nivel|extra] */
    private static String unpack(String packed) {
        String[] stats = {"HP", "Atk", "Def", "SpA", "SpD", "Spe"};
        StringBuilder out = new StringBuilder();
        for (String set : packed.split("]")) {
            String[] f = set.split("\\|", -1);
            if (f.length < 11) continue;
            out.append(f[1].isEmpty() ? f[0] : f[1]);
            if (!f[7].isEmpty()) out.append(" (").append(f[7]).append(')');
            if (!f[2].isEmpty()) out.append(" @ ").append(f[2]);
            out.append('\n');
            if (!f[3].isEmpty()) out.append("Ability: ").append(f[3]).append('\n');
            if (!f[10].isEmpty()) out.append("Level: ").append(f[10]).append('\n');
            if (f[9].equals("S")) out.append("Shiny: Yes\n");
            if (f.length > 11) {
                String[] extra = f[11].split(",", -1);
                if (extra.length > 5 && !extra[5].isEmpty()) out.append("Tera Type: ").append(extra[5]).append('\n');
            }
            appendStats(out, "EVs: ", f[6], stats);
            if (!f[5].isEmpty()) out.append(f[5]).append(" Nature\n");
            appendStats(out, "IVs: ", f[8], stats);
            for (String move : f[4].split(",")) {
                if (!move.isEmpty()) out.append("- ").append(move).append('\n');
            }
            out.append('\n');
        }
        return out.toString();
    }

    private static void appendStats(StringBuilder out, String label, String values, String[] names) {
        String[] v = values.split(",", -1);
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < v.length && i < names.length; i++) {
            if (!v[i].isEmpty()) parts.add(v[i] + " " + names[i]);
        }
        if (!parts.isEmpty()) out.append(label).append(String.join(" / ", parts)).append('\n');
    }

    private static void give(CommandSourceStack source, ServerPlayer player, String text) {
        var team = TeamBuilder.build(text);
        if (!team.errors().isEmpty() || team.pokemon().isEmpty()) {
            fail(source, "No se entregó nada: " + String.join("; ", team.errors()));
            return;
        }
        // La party manda lo que no cabe al primer hueco libre del PC: nunca reemplaza nada
        var party = PlayerExtensionsKt.party(player);
        int given = 0;
        for (Pokemon pokemon : team.pokemon()) {
            if (party.add(pokemon)) given++;
        }
        int total = team.pokemon().size();
        int count = given;
        source.sendSuccess(() -> Component.literal("Entregados " + count + " de " + total + " Pokémon a "
                + player.getGameProfile().getName()), true);
        if (count < total) fail(source, "No había espacio para el resto (party y PC llenos)");
    }
}
