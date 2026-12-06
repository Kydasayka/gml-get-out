package ru.gml.gmlgetout.ui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import ru.gml.gmlgetout.GmlBridge;
import ru.gml.gmlgetout.config.GmlBridgeConfig;
import ru.gml.gmlgetout.packet.PacketRules;
import ru.gml.gmlgetout.preset.PresetService;
import ru.gml.gmlgetout.ui.widgets.Ui;
import ru.gml.gmlgetout.util.IO;
import ru.gml.gmlgetout.util.Json;

import java.nio.file.Files;

/** Raw JSON editor for packets.json. Presets populate this file; advanced users can edit and test it here. */
public final class GmlPacketsScreen extends GmlScreen {
    private MultiLineEditBox editor;

    public GmlPacketsScreen(Screen parent) {
        super(Component.translatable("gmlgetout.screen.packets"), parent);
    }

    @Override
    protected void init() {
        editor = new MultiLineEditBox(font, 8, 30, width - 16, Math.max(80, height - 76),
                Component.translatable("gmlgetout.packets.placeholder"),
                Component.translatable("gmlgetout.screen.packets"));
        editor.setCharacterLimit(2_000_000);
        editor.setValue(currentText());
        addRenderableWidget(editor);
        setFocused(editor);

        int bottom = height - 38;
        int gap = 4;
        int buttonWidth = Math.max(54, (width - 16 - gap * 4) / 5);
        addRenderableWidget(Ui.button(Component.translatable("gmlgetout.packets.save"), 8, bottom, buttonWidth, 20,
                ignored -> save()));
        addRenderableWidget(Ui.button(Component.translatable("gmlgetout.packets.test"), 8 + buttonWidth + gap,
                bottom, buttonWidth, 20, ignored -> validateAndTest()));
        addRenderableWidget(Ui.button(Component.translatable("gmlgetout.packets.format"),
                8 + 2 * (buttonWidth + gap), bottom, buttonWidth, 20, ignored -> format()));
        addRenderableWidget(Ui.button(Component.translatable("gmlgetout.packets.reset"),
                8 + 3 * (buttonWidth + gap), bottom, buttonWidth, 20, ignored -> confirmReset()));
        addRenderableWidget(Ui.button(Component.translatable("gmlgetout.common.back"),
                8 + 4 * (buttonWidth + gap), bottom, buttonWidth, 20, ignored -> onClose()));
    }

    private String currentText() {
        if (Files.isRegularFile(GmlBridgeConfig.packetsFile())) {
            try {
                return IO.readString(GmlBridgeConfig.packetsFile(), 4L * 1024 * 1024);
            } catch (Exception ignored) {
            }
        }
        return Json.PRETTY.toJson(PacketRules.defaults().toJson());
    }

    private void save() {
        PresetService service = GmlBridge.get().presets();
        if (service == null) {
            setStatus(Component.translatable("gmlgetout.error.not_initialized").getString(), true);
            return;
        }
        try {
            JsonObject root = Json.object(editor.getValue());
            service.savePacketRules(root);
            setStatus(Component.translatable("gmlgetout.packets.saved").getString(), false);
            editor.setValue(Json.PRETTY.toJson(root));
        } catch (Exception e) {
            setStatus(Component.translatable("gmlgetout.packets.invalid", e.getMessage()).getString(), true);
        }
    }

    private void validateAndTest() {
        try {
            JsonObject root = Json.object(editor.getValue());
            PacketRules rules = PacketRules.fromJson(root);
            var errors = rules.validate();
            if (!errors.isEmpty()) {
                setStatus(String.join("; ", errors), true);
                return;
            }
            var test = rules.testSignature();
            String headers = test.headers().isEmpty() ? "no signature headers" : String.join("; ",
                    test.headers().entrySet().stream().map(entry -> entry.getKey() + ": " + entry.getValue()).toList());
            if (headers.length() > 180) {
                headers = headers.substring(0, 180) + "...";
            }
            setStatus(Component.translatable("gmlgetout.packets.test_ok", headers).getString(), false);
        } catch (Exception e) {
            setStatus(Component.translatable("gmlgetout.packets.invalid", e.getMessage()).getString(), true);
        }
    }

    private void format() {
        try {
            JsonObject root = Json.object(editor.getValue());
            editor.setValue(Json.PRETTY.toJson(root));
            setStatus(Component.translatable("gmlgetout.packets.formatted").getString(), false);
        } catch (Exception e) {
            setStatus(Component.translatable("gmlgetout.packets.invalid", e.getMessage()).getString(), true);
        }
    }

    private void confirmReset() {
        minecraft.setScreen(new ConfirmScreen(confirmed -> {
            minecraft.setScreen(this);
            if (!confirmed) {
                return;
            }
            PresetService service = GmlBridge.get().presets();
            if (service == null) {
                setStatus(Component.translatable("gmlgetout.error.not_initialized").getString(), true);
                return;
            }
            try {
                PacketRules rules = service.resetPacketRules();
                editor.setValue(Json.PRETTY.toJson(rules.toJson()));
                setStatus(Component.translatable("gmlgetout.packets.reset_done").getString(), false);
            } catch (Exception e) {
                setStatus(Component.translatable("gmlgetout.packets.invalid", e.getMessage()).getString(), true);
            }
        }, Component.translatable("gmlgetout.screen.packets"),
                Component.translatable("gmlgetout.packets.confirm_reset"),
                Component.translatable("gmlgetout.common.yes"), Component.translatable("gmlgetout.common.no")));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawString(font, trim(packetsPathText(), width - 16), 8, 19, Ui.COLOR_MUTED, false);
    }

    private static String packetsPathText() {
        try {
            return GmlBridgeConfig.gameDir().relativize(GmlBridgeConfig.packetsFile()).toString()
                    .replace('\\', '/');
        } catch (RuntimeException e) {
            return GmlBridgeConfig.packetsFile().toString();
        }
    }

    private String trim(String value, int maxWidth) {
        if (value == null || font.width(value) <= maxWidth) {
            return value == null ? "" : value;
        }
        StringBuilder result = new StringBuilder();
        for (char c : value.toCharArray()) {
            if (font.width(result.toString() + c) > maxWidth - font.width("...")) {
                break;
            }
            result.append(c);
        }
        return result + "...";
    }
}
