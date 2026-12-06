package ru.gml.gmlgetout.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.ScreenEvent;
import ru.gml.gmlgetout.config.GmlBridgeConfig;
import ru.gml.gmlgetout.ui.GmlMainMenuScreen;
import ru.gml.gmlgetout.ui.widgets.Ui;

/** Adds one compact GML entry point to the vanilla title screen. */
public final class GmlMainMenuIntegration {
    private GmlMainMenuIntegration() {
    }

    public static void onScreenInit(ScreenEvent.Init.Post event) {
        if (!GmlBridgeConfig.SHOW_TITLE_BUTTONS.get() || !(event.getScreen() instanceof TitleScreen screen)) {
            return;
        }
        // A single small button in the bottom-left corner keeps the vanilla layout untouched. It opens the
        // GML menu screen with login/pack/server/presets/packets/settings.
        int buttonWidth = Math.min(76, Math.max(44, screen.width / 2 - 112));
        int x = 8;
        int y = Math.max(8, screen.height - 52);
        event.addListener(Ui.button(Component.literal("GML..."), x, y, buttonWidth, 20,
                Component.translatable("gmlgetout.button.tooltip"),
                ignored -> Minecraft.getInstance().setScreen(new GmlMainMenuScreen(screen))));
    }
}
