package ru.gml.gmlgetout.ui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import ru.gml.gmlgetout.ui.widgets.Ui;

import java.util.function.Consumer;

/** Small text prompt used by the preset and packet screens (no third-party UI library). */
public final class GmlPromptScreen extends GmlScreen {
    public record Result(String text, boolean checked) {
    }

    private final Component label;
    private final Component hint;
    private final String initial;
    private final Component checkboxLabel;
    private final boolean checkboxDefault;
    private final Consumer<Result> onConfirm;
    private EditBox field;
    private Checkbox checkbox;

    public GmlPromptScreen(Screen parent, Component title, Component label, Component hint, String initial,
                           Component checkboxLabel, boolean checkboxDefault, Consumer<Result> onConfirm) {
        super(title, parent);
        this.label = label;
        this.hint = hint;
        this.initial = initial == null ? "" : initial;
        this.checkboxLabel = checkboxLabel;
        this.checkboxDefault = checkboxDefault;
        this.onConfirm = onConfirm;
    }

    @Override
    protected void init() {
        int width = Math.min(360, this.width - 24);
        int left = (this.width - width) / 2;
        int y = this.height / 2 - 50;
        field = Ui.field(font, left, y + 24, width, 20, initial, 4096);
        addRenderableWidget(field);
        if (checkboxLabel != null) {
            checkbox = Ui.checkbox(checkboxLabel, font, left, y + 50, checkboxDefault, (box, value) -> {
            });
            addRenderableWidget(checkbox);
        }
        addRenderableWidget(Ui.button(Component.translatable("gmlgetout.common.ok"), left, y + 78, (width - 4) / 2, 20,
                ignored -> confirm()));
        addRenderableWidget(Ui.button(Component.translatable("gmlgetout.common.cancel"), left + (width - 4) / 2 + 4,
                y + 78, (width - 4) / 2, 20, ignored -> onClose()));
        setFocused(field);
    }

    private void confirm() {
        String text = field == null ? "" : field.getValue().trim();
        boolean checked = checkbox != null && checkbox.selected();
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
        if (onConfirm != null) {
            onConfirm.accept(new Result(text, checked));
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            confirm();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int width = Math.min(360, this.width - 24);
        int left = (this.width - width) / 2;
        int y = this.height / 2 - 50;
        graphics.drawString(font, label, left, y, Ui.COLOR_TEXT, false);
        if (hint != null) {
            graphics.drawWordWrap(font, hint, left, y + 110, width, Ui.COLOR_MUTED);
        }
    }
}
