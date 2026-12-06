package ru.gml.gmlgetout.ui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import ru.gml.gmlgetout.ui.widgets.Ui;

/** Base screen with a parent, title, status line and safe client-thread helper. */
public abstract class GmlScreen extends Screen {
    protected final Screen parent;
    private String status = "";
    private int statusColor = Ui.COLOR_MUTED;

    protected GmlScreen(Component title, Screen parent) {
        super(title);
        this.parent = parent;
    }

    protected void setStatus(String value, int color) {
        this.status = value == null ? "" : value;
        this.statusColor = color;
    }

    protected void setStatus(String value, boolean error) {
        setStatus(value, error ? Ui.COLOR_ERROR : Ui.COLOR_OK);
    }

    protected String status() {
        return status;
    }

    protected void client(Runnable runnable) {
        if (minecraft != null) {
            minecraft.execute(runnable);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 10, 0xFFFFFF);
        if (!status.isEmpty()) {
            int lines = Math.min(3, status.split("\n").length);
            int y = statusY() - (lines - 1) * 10;
            for (String line : status.split("\n")) {
                if (y < height - 4) {
                    graphics.drawCenteredString(font, Component.literal(line), width / 2, y, statusColor);
                    y += 10;
                }
            }
        }
    }

    protected int statusY() {
        return height - 12;
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    protected int panelWidth() {
        return Math.min(420, width - 20);
    }

    protected int panelLeft() {
        return (width - panelWidth()) / 2;
    }
}
