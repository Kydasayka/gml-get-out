package ru.gml.gmlgetout.config;

import net.minecraft.client.gui.screens.Screen;
import ru.gml.gmlgetout.ui.GmlSettingsScreen;

/** Required config package entry point; keeps callers independent from the UI package. */
public final class ConfigScreen extends GmlSettingsScreen {
    public ConfigScreen(Screen parent) {
        super(parent);
    }
}
