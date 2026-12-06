package ru.gml.gmlgetout.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.ScreenEvent;
import ru.gml.gmlgetout.config.GmlBridgeConfig;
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
        // Keep the vanilla menu, Options/Quit and the version/copyright lines untouched. The GML row sits in the
        // free strip between the splash/logo and the first vanilla button.
        int vanillaTop = screen.height / 4 + 48;
        int y = Math.max(24, vanillaTop - 30);
        int gap = 4;
        int buttonWidth = Math.max(56, (screen.width - 16 - gap * 3) / 4);
        int x = 8;
        Component tooltip = Component.translatable("gmlgetout.button.tooltip");
        event.addListener(Ui.button(Component.translatable("gmlgetout.button.short.login"), x, y, buttonWidth, 20,
                tooltip, ignored -> Minecraft.getInstance().setScreen(new GmlLoginScreen(screen))));
        x += buttonWidth + gap;
        event.addListener(Ui.button(Component.translatable("gmlgetout.button.short.pack"), x, y, buttonWidth, 20,
                tooltip, ignored -> Minecraft.getInstance().setScreen(new GmlPackScreen(screen))));
        x += buttonWidth + gap;
        event.addListener(Ui.button(Component.translatable("gmlgetout.button.short.server"), x, y, buttonWidth, 20,
                tooltip, ignored -> Minecraft.getInstance().setScreen(new GmlServerScreen(screen))));
        x += buttonWidth + gap;
        event.addListener(Ui.button(Component.translatable("gmlgetout.button.short.settings"), x, y, buttonWidth, 20,
                tooltip, ignored -> Minecraft.getInstance().setScreen(new GmlSettingsScreen(screen))));
    }
}
