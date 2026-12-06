package ru.gml.gmlgetout.ui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import ru.gml.gmlgetout.ui.widgets.Ui;

/** Compact entry menu opened from the single GML... button on the vanilla title screen. */
public final class GmlMainMenuScreen extends GmlScreen {
    public GmlMainMenuScreen(Screen parent) {
        super(Component.literal("GML: Get Out!"), parent);
    }

    @Override
    protected void init() {
        int buttonWidth = Math.min(240, width - 48);
        int gap = 4;
        int count = 7;
        int total = count * 20 + (count - 1) * gap;
        int y = Math.max(36, (height - total) / 2);
        int x = (width - buttonWidth) / 2;

        addRenderableWidget(Ui.button(Component.translatable("gmlgetout.button.login"), x, y, buttonWidth, 20,
                ignored -> minecraft.setScreen(new GmlLoginScreen(this))));
        y += 24;
        addRenderableWidget(Ui.button(Component.translatable("gmlgetout.button.pack"), x, y, buttonWidth, 20,
                ignored -> minecraft.setScreen(new GmlPackScreen(this))));
        y += 24;
        addRenderableWidget(Ui.button(Component.translatable("gmlgetout.button.server"), x, y, buttonWidth, 20,
                ignored -> minecraft.setScreen(new GmlServerScreen(this))));
        y += 24;
        addRenderableWidget(Ui.button(Component.translatable("gmlgetout.menu.presets"), x, y, buttonWidth, 20,
                ignored -> minecraft.setScreen(new GmlPresetsScreen(this))));
        y += 24;
        addRenderableWidget(Ui.button(Component.translatable("gmlgetout.menu.packets"), x, y, buttonWidth, 20,
                ignored -> minecraft.setScreen(new GmlPacketsScreen(this))));
        y += 24;
        addRenderableWidget(Ui.button(Component.translatable("gmlgetout.button.settings"), x, y, buttonWidth, 20,
                ignored -> minecraft.setScreen(new GmlSettingsScreen(this))));
        y += 24;
        addRenderableWidget(Ui.button(Component.translatable("gmlgetout.common.back"), x, y, buttonWidth, 20,
                ignored -> onClose()));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, Component.translatable("gmlgetout.menu.subtitle"), width / 2, 24,
                Ui.COLOR_MUTED);
    }
}
