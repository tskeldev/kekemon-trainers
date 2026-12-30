package cl.kekemon.trainers.client;

import cl.kekemon.trainers.Network;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class TrainerConfigScreen extends Screen {
    private final int entityId;
    private final String initialName;
    private EditBox name;

    public TrainerConfigScreen(int entityId, String name) {
        super(Component.literal("Configurar entrenador"));
        this.entityId = entityId;
        this.initialName = name;
    }

    @Override
    protected void init() {
        String current = name == null ? initialName : name.getValue();
        name = new EditBox(font, width / 2 - 100, height / 2 - 20, 200, 20, Component.literal("Nombre"));
        name.setMaxLength(Network.MAX_NAME);
        name.setValue(current);
        addRenderableWidget(name);
        addRenderableWidget(Button.builder(Component.literal("Guardar"), button -> {
            ClientPlayNetworking.send(new Network.SaveConfig(entityId, name.getValue()));
            onClose();
        }).bounds(width / 2 - 100, height / 2 + 12, 98, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancelar"), button -> onClose())
                .bounds(width / 2 + 2, height / 2 + 12, 98, 20).build());
        setInitialFocus(name);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, height / 2 - 50, 0xFFFFFF);
        graphics.drawString(font, "Nombre", width / 2 - 100, height / 2 - 32, 0xA0A0A0);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
