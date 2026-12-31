package cl.kekemon.trainers.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.concurrent.CompletableFuture;

/** Busca en los servidores de Mojang la skin de una cuenta. */
final class AccountSkin {
    record Info(String url, boolean slim) {}

    static CompletableFuture<Info> find(String name) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                String id = json("https://api.mojang.com/users/profiles/minecraft/" + name).get("id").getAsString();
                var profile = json("https://sessionserver.mojang.com/session/minecraft/profile/" + id);
                String encoded = profile.getAsJsonArray("properties").get(0).getAsJsonObject().get("value").getAsString();
                var textures = JsonParser.parseString(new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8))
                        .getAsJsonObject().getAsJsonObject("textures");
                var skin = textures.getAsJsonObject("SKIN");
                boolean slim = skin.has("metadata")
                        && "slim".equals(skin.getAsJsonObject("metadata").get("model").getAsString());
                return new Info(skin.get("url").getAsString(), slim);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    private static JsonObject json(String url) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10)).build();
        var response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
        return JsonParser.parseString(response.body()).getAsJsonObject();
    }
}
