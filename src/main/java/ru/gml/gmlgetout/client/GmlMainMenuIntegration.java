package ru.gml.gmlgetout.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.ScreenEvent;
import ru.gml.gmlgetout.config.GmlBridgeConfig;
import ru.gml.gmlgetout.ui.GmlDownloadScreen;
import ru.gml.gmlgetout.ui.GmlLoginScreen;
import ru.gml.gmlgetout.ui.GmlPackScreen;
import ru.gml.gmlgetout.ui.GmlServerScreen;
import ru.gml.gmlgetout.ui.GmlSettingsScreen;
import ru.gml.gmlgetout.ui.widgets.Ui;

/** Adds the four GML entry points to the vanilla title screen. */
public final class GmlMainMenuIntegration {
    private GmlMainMenuIntegration() {
    }

    public static void onScreenInit(ScreenEvent.Init.Post event) {
        if (!GmlBridgeConfig.SHOW_TITLE_BUTTONS.get() || !(event.getScreen() instanceof TitleScreen screen)) {
            return;
        }
        int buttonWidth = Math.min(150, Math.max(120, (screen.width - 16) / 2));
        int left = screen.width / 2 - buttonWidth - 2;
        int right = screen.width / 2 + 2;
        int y1 = screen.height - 52;
        int y2 = screen.height - 30;
        event.addListener(Ui.button(Component.translatable("gmlgetout.button.login"), left, y1, buttonWidth, 20,
                ignored -> Minecraft.getInstance().setScreen(new GmlLoginScreen(screen))));
        event.addListener(Ui.button(Component.translatable("gmlgetout.button.pack"), right, y1, buttonWidth, 20,
                ignored -> Minecraft.getInstance().setScreen(new GmlPackScreen(screen))));
        event.addListener(Ui.button(Component.translatable("gmlgetout.button.server"), left, y2, buttonWidth, 20,
                ignored -> Minecraft.getInstance().setScreen(new GmlServerScreen(screen))));
        event.addListener(Ui.button(Component.translatable("gmlgetout.button.settings"), right, y2, buttonWidth, 20,
                ignored -> Minecraft.getInstance().setScreen(new GmlSettingsScreen(screen))));
    }
}
