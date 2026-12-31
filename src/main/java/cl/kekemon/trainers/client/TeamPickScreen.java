package cl.kekemon.trainers.client;

import cl.kekemon.trainers.TeamPickNet;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Elegir los Pokémon (hasta 3, en orden) para el combate en equipo. */
public class TeamPickScreen extends Screen {
    private final TeamPickNet.Open data;
    private final List<Integer> chosen = new ArrayList<>();
    private final int needed;
    private boolean sent;

    public TeamPickScreen(TeamPickNet.Open data) {
        super(Component.literal("Elige tus Pokémon"));
        this.data = data;
        int available = (int) data.names().stream().filter(n -> !n.getString().isEmpty()).count();
        needed = Math.min(3, available);
    }

    @Override
    protected void init() {
        int y = 40;
        for (int i = 0; i < data.names().size(); i++) {
            Component name = data.names().get(i);
            if (name.getString().isEmpty()) continue;
            int slot = i;
            int order = chosen.indexOf(i);
            Component text = Component.literal(order < 0 ? "" : "[" + (order + 1) + "] ").append(name);
            addRenderableWidget(Button.builder(text, b -> {
                if (!chosen.remove((Integer) slot) && chosen.size() < needed) chosen.add(slot);
                rebuildWidgets();
            }).bounds(width / 2 - 100, y, 200, 20).build());
            y += 22;
        }
        Button confirm = addRenderableWidget(Button.builder(Component.literal("Confirmar"), b -> {
            sent = true;
            ClientPlayNetworking.send(new TeamPickNet.Picked(data.session(), List.copyOf(chosen)));
            minecraft.setScreen(null);
        }).bounds(width / 2 - 100, height - 28, 98, 20).build());
        confirm.active = chosen.size() == needed;
        addRenderableWidget(Button.builder(Component.literal("Cancelar"), b -> onClose())
                .bounds(width / 2 + 2, height - 28, 98, 20).build());
    }

    @Override
    public void onClose() {
        if (!sent) {
            sent = true;
            ClientPlayNetworking.send(new TeamPickNet.Picked(data.session(), List.of()));
        }
        super.onClose();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, "Elige " + needed + " Pokémon (" + chosen.size() + "/" + needed + ")",
                width / 2, 20, 0xFFFFFF);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
