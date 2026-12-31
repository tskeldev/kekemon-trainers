package cl.kekemon.trainers.client;

import cl.kekemon.trainers.Network;
import cl.kekemon.trainers.TrainerConfig;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public class TrainerConfigScreen extends Screen {
    private static final String[] TABS = {"General", "Equipo", "Diálogos", "Reglas", "Premios", "Logro", "Raid"};
    private static final String[] DIALOG_LABELS = {"Saludo al empezar", "Cuando él gana",
            "Cuando él pierde", "Cuando le queda 1 Pokémon"};

    private final int entityId;
    private final CompoundTag draft;
    private String name;
    private String skinSource = "";
    private String status = "";
    private int tab;
    /** -1 = equipo completo; 0 a 5 = un Pokémon. */
    private int slot = -1;
    private final List<String[]> labels = new ArrayList<>();

    public TrainerConfigScreen(Network.OpenConfig data) {
        super(Component.literal("Configurar entrenador"));
        entityId = data.entityId();
        name = data.name();
        draft = data.settings().copy();
    }

    private int left() { return width / 2 - 154; }

    private Button button(String text, int x, int y, int w, Runnable action) {
        return addRenderableWidget(Button.builder(Component.literal(text), b -> action.run()).bounds(x, y, w, 20).build());
    }

    private void label(String text, int x, int y) {
        labels.add(new String[]{text, String.valueOf(x), String.valueOf(y)});
    }

    private EditBox field(int x, int y, int w, int max, String value, Consumer<String> save) {
        EditBox box = new EditBox(font, x, y, w, 18, Component.empty());
        box.setMaxLength(max);
        box.setValue(value);
        box.setResponder(save);
        return addRenderableWidget(box);
    }

    private void area(int x, int y, int w, int h, String value, Consumer<String> save) {
        MultiLineEditBox box = new MultiLineEditBox(font, x, y, w, h, Component.empty(), Component.empty());
        box.setCharacterLimit(8000);
        box.setValue(value);
        box.setValueListener(save);
        addRenderableWidget(box);
    }

    private void toggle(String text, String key, int x, int y, int w, String on, String off) {
        button(text + ": " + (draft.getBoolean(key) ? on : off), x, y, w, () -> {
            draft.putBoolean(key, !draft.getBoolean(key));
            rebuildWidgets();
        });
    }

    private void show(int newTab) {
        tab = newTab;
        rebuildWidgets();
    }

    @Override
    protected void init() {
        labels.clear();
        int x = left();
        // Los NPC raid tienen una pestaña más
        int count = draft.getBoolean("raid") ? TABS.length : TABS.length - 1;
        int step = 312 / count;
        for (int i = 0; i < count; i++) {
            int index = i;
            button(TABS[i], x + i * step, 6, step - 2, () -> show(index)).active = i != tab;
        }
        switch (tab) {
            case 0 -> general(x);
            case 1 -> team(x);
            case 2 -> dialogs(x);
            case 3 -> rules(x);
            case 4 -> rewards(x);
            case 5 -> achievement(x);
            default -> raid(x);
        }
        button("Guardar", width / 2 - 100, height - 24, 98, this::save);
        button("Cerrar", width / 2 + 2, height - 24, 98, this::onClose);
    }

    private void general(int x) {
        label("Nombre", x, 34);
        field(x, 45, 308, Network.MAX_NAME, name, v -> name = v);
        label("Skin: nombre de cuenta, enlace a PNG o archivo", x, 72);
        field(x, 83, 236, 500, skinSource, v -> skinSource = v);
        button("Aplicar", x + 240, 82, 68, this::loadSkin);
        label("También puedes arrastrar el PNG (64x64) sobre esta ventana", x, 108);
        toggle("Brazos", "slim", x, 124, 150, "finos", "normales");
    }

    private List<String> blocks() {
        List<String> list = new ArrayList<>();
        for (String block : draft.getString("team").replace("\r", "").split("\n\\s*\n")) {
            if (!block.isBlank()) list.add(block.strip());
        }
        return list;
    }

    private void setBlock(int index, String value) {
        List<String> list = blocks();
        // Los huecos vacíos se descartan al guardar
        while (list.size() <= index) list.add("");
        list.set(index, value.replaceAll("\n\\s*\n", "\n"));
        list.removeIf(String::isBlank);
        draft.putString("team", String.join("\n\n", list));
    }

    private void team(int x) {
        List<String> list = blocks();
        button("Todo", x, 30, 50, () -> { slot = -1; rebuildWidgets(); }).active = slot != -1;
        for (int i = 0; i < 6; i++) {
            int index = i;
            button(String.valueOf(i + 1) + (i < list.size() ? "" : " +"), x + 54 + i * 42, 30, 40,
                    () -> { slot = index; rebuildWidgets(); }).active = slot != i;
        }
        // Un hueco vacío siempre edita la siguiente posición libre
        if (slot > list.size()) slot = list.size();
        label(slot < 0 ? "Pega el equipo de Showdown o un enlace de pokepast.es" : "Pokémon " + (slot + 1)
                + ": edita cualquier dato (formato Showdown)", x, 54);
        int h = height - 66 - 30;
        if (slot < 0) {
            area(x, 65, 308, h, draft.getString("team"), v -> draft.putString("team", v));
        } else {
            int current = slot;
            area(x, 65, 308, h, current < list.size() ? list.get(current) : "", v -> setBlock(current, v));
        }
    }

    private void dialogs(int x) {
        for (int i = 0; i < 4; i++) {
            String key = TrainerConfig.DIALOGS[i];
            int y = 30 + i * 38;
            label(DIALOG_LABELS[i], x, y);
            field(x, y + 11, 220, 200, draft.getString("d_" + key), v -> draft.putString("d_" + key, v));
            toggle("Ver", "p_" + key, x + 224, y + 10, 84, "todos", "rival");
        }
        label("{jugador} se cambia por el nombre del rival", x, 184);
    }

    private void rules(int x) {
        toggle("Nivel 50", "level50", x, 34, 308, "sí", "no");
        toggle("Orden del equipo", "random", x, 58, 308, "aleatorio", "como está escrito");
        toggle("Formato", "doubles", x, 82, 308, "dobles (VGC)", "individual");
        label("Victorias máximas por jugador (0 = sin límite)", x, 112);
        field(x, 123, 80, 4, String.valueOf(draft.getInt("maxWins")), v -> {
            if (v.matches("\\d{0,4}")) draft.putInt("maxWins", v.isEmpty() ? 0 : Integer.parseInt(v));
        });
        label("Música: enlace .ogg, archivo.ogg o id de sonido", x, 148);
        field(x, 159, 308, 500, draft.getString("music"), v -> draft.putString("music", v));
    }

    private void rewards(int x) {
        label("Un premio por línea: cobblemon:rare_candy 3", x, 32);
        label("o un comando: /xp add {jugador} 10", x, 43);
        area(x, 56, 308, height - 56 - 32, draft.getString("rewards"), v -> draft.putString("rewards", v));
    }

    private void achievement(int x) {
        label("Título (vacío = sin logro)", x, 30);
        field(x, 41, 308, 60, draft.getString("achTitle"), v -> draft.putString("achTitle", v));
        label("Descripción", x, 66);
        field(x, 77, 308, 120, draft.getString("achDescription"), v -> draft.putString("achDescription", v));
        label("Ícono (id de objeto, vacío = Poké Ball)", x, 102);
        field(x, 113, 308, 100, draft.getString("achIcon"), v -> draft.putString("achIcon", v));
        button("Anunciar en el chat: " + (draft.getBoolean("achAnnounce") ? "sí" : "no"), x, 140, 308, () -> {
            draft.putBoolean("achAnnounce", !draft.getBoolean("achAnnounce"));
            rebuildWidgets();
        });
        toggle("Diálogo al ser derrotado", "muteDefeat", x, 164, 308, "desactivado", "activado");
    }

    private void number(String text, String key, int x, int y) {
        label(text, x, y);
        field(x, y + 11, 150, 5, String.valueOf(draft.getInt(key)), v -> {
            if (v.matches("\\d{1,5}")) draft.putInt(key, Integer.parseInt(v));
        });
    }

    private void raid(int x) {
        number("Jugadores máximos (1-8)", "raidMax", x, 30);
        number("Vida del boss % (300 = x3)", "raidHp", x + 158, 30);
        number("Vida extra por jugador %", "raidPerPlayer", x, 64);
        label("Tamaño (x)", x + 158, 64);
        field(x + 158, 75, 150, 4, String.valueOf(draft.getDouble("raidSize")), v -> {
            if (v.matches("\\d{1,2}(\\.\\d)?")) draft.putDouble("raidSize", Double.parseDouble(v));
        });
        number("Defensa y Def. Esp. +%", "raidDef", x, 98);
        number("Ataque y At. Esp. +%", "raidAtk", x + 158, 98);
        toggle("Apariencia", "raidPokemon", x, 134, 308, "Pokémon gigante", "skin");
        label("Modelo (vacío = el primer Pokémon del equipo)", x, 160);
        field(x, 171, 308, 100, draft.getString("raidModel"), v -> draft.putString("raidModel", v));
    }

    private void save() {
        ClientPlayNetworking.send(new Network.SaveConfig(entityId, name, draft));
        onClose();
    }

    @Override
    public void onFilesDrop(List<Path> paths) {
        if (tab != 0 || paths.isEmpty()) return;
        skinSource = paths.get(0).toString();
        loadSkin();
        rebuildWidgets();
    }

    /** Lee el archivo o descarga el enlace en el equipo del jugador y lo envía al servidor. */
    private void loadSkin() {
        String source = skinSource.strip().replace("\"", "");
        if (source.isEmpty()) return;
        status = "Cargando skin...";
        if (source.matches("[A-Za-z0-9_]{1,16}")) {
            // Parece un nombre de cuenta: se busca su skin en Mojang
            AccountSkin.find(source).whenComplete((info, error) -> minecraft.execute(() -> {
                if (error != null) {
                    status = "No encontré la skin de la cuenta " + source;
                    return;
                }
                draft.putBoolean("slim", info.slim());
                download(info.url());
            }));
            return;
        }
        if (source.startsWith("https://") || source.startsWith("http://")) {
            download(source);
            return;
        }
        try (var in = Files.newInputStream(Path.of(source))) {
            sendSkin(in.readNBytes(Network.MAX_SKIN + 1));
        } catch (IOException | RuntimeException e) {
            status = "No se pudo leer el archivo";
        }
    }

    private void download(String source) {
            try {
                var client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build();
                var request = HttpRequest.newBuilder(URI.create(source)).timeout(Duration.ofSeconds(10)).build();
                client.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream()).whenComplete((response, error) -> {
                    byte[] data = null;
                    if (error == null) {
                        try (var in = response.body()) {
                            data = in.readNBytes(Network.MAX_SKIN + 1);
                        } catch (IOException ignored) {
                            // se informa abajo
                        }
                    }
                    byte[] result = data;
                    minecraft.execute(() -> sendSkin(result));
                });
            } catch (IllegalArgumentException e) {
                status = "Enlace no válido";
            }
    }

    private void sendSkin(byte[] data) {
        if (data == null || !Network.isSkin(data)) {
            status = "Debe ser un PNG de 64x64 (menos de 30 KB)";
            return;
        }
        ClientPlayNetworking.send(new Network.UploadSkin(entityId, data));
        status = "Skin enviada. Pulsa Guardar para aplicar el tipo de brazos";
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        for (String[] l : labels) {
            graphics.drawString(font, l[0], Integer.parseInt(l[1]), Integer.parseInt(l[2]), 0xD0D0D0);
        }
        if (tab == 0) graphics.drawString(font, status, left(), 150, 0xFFFF80);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
