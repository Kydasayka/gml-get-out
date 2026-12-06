package ru.gml.gmlgetout.ui.widgets;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import ru.gml.gmlgetout.config.ConfigEntry;

import java.util.Locale;

/** Small vanilla-widget helpers. No third-party UI dependency is required. */
public final class Ui {
    public static final int COLOR_TEXT = 0xE0E0E0;
    public static final int COLOR_MUTED = 0xA0A0A0;
    public static final int COLOR_OK = 0x55FF55;
    public static final int COLOR_WARN = 0xFFFF55;
    public static final int COLOR_ERROR = 0xFF5555;
    public static final int COLOR_ACCENT = 0x7FB8FF;

    private Ui() {
    }

    public static Button button(Component message, int x, int y, int width, int height, Button.OnPress onPress) {
        return Button.builder(message, onPress).bounds(x, y, width, height).build();
    }

    public static Button button(Component message, int x, int y, int width, int height, Component tooltip,
                                Button.OnPress onPress) {
        return Button.builder(message, onPress).bounds(x, y, width, height)
                .tooltip(Tooltip.create(tooltip)).build();
    }

    public static EditBox field(Font font, int x, int y, int width, int height, String value, int maxLength) {
        EditBox box = new EditBox(font, x, y, width, height, Component.empty());
        box.setMaxLength(maxLength);
        box.setValue(value == null ? "" : value);
        return box;
    }

    public static EditBox maskedField(Font font, int x, int y, int width, int height, String value, int maxLength) {
        EditBox box = field(font, x, y, width, height, value, maxLength);
        box.setFormatter((text, cursor) -> FormattedCharSequence.forward("*".repeat(text.length()), Style.EMPTY));
        return box;
    }

    public static Checkbox checkbox(Component message, Font font, int x, int y, boolean selected,
                                    Checkbox.OnValueChange onChange) {
        return Checkbox.builder(message, font).pos(x, y).selected(selected).onValueChange(onChange).build();
    }

    public static void label(GuiGraphics graphics, Font font, Component text, int x, int y) {
        graphics.drawString(font, text, x, y, COLOR_TEXT, false);
    }

    public static void label(GuiGraphics graphics, Font font, Component text, int x, int y, int color) {
        graphics.drawString(font, text, x, y, color, false);
    }

    public static void label(GuiGraphics graphics, Font font, String text, int x, int y, int color) {
        graphics.drawString(font, text, x, y, color, false);
    }

    public static void centered(GuiGraphics graphics, Font font, Component text, int centerX, int y) {
        graphics.drawCenteredString(font, text, centerX, y, COLOR_TEXT);
    }

    public static Component tr(String key, Object... args) {
        return Component.translatable(key, args);
    }

    public static String prettyKey(String key) {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            if (i > 0 && Character.isUpperCase(c)) {
                result.append(' ');
            }
            result.append(Character.toLowerCase(c));
        }
        return result.toString();
    }

    public static Component configLabel(ConfigEntry entry) {
        String translated = net.minecraft.locale.Language.getInstance()
                .getOrDefault("gmlgetout.config." + entry.section() + "." + entry.key(), prettyKey(entry.key()));
        return Component.literal(translated);
    }

    public static String enumText(String value) {
        return value == null ? "" : value.replace('_', ' ').toLowerCase(Locale.ROOT);
    }

    public static void tooltip(GuiGraphics graphics, Font font, java.util.List<Component> lines, int mouseX, int mouseY) {
        if (!lines.isEmpty()) {
            graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
        }
    }

    public static void openFolder(java.nio.file.Path path) {
        try {
            net.minecraft.Util.getPlatform().openFile(path.toFile());
        } catch (RuntimeException ignored) {
        }
    }

    public static void copy(String value) {
        Minecraft.getInstance().keyboardHandler.setClipboard(value == null ? "" : value);
    }
}
