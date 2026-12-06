package ru.gml.gmlgetout.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import ru.gml.gmlgetout.GmlBridge;
import ru.gml.gmlgetout.packet.PacketRules;
import ru.gml.gmlgetout.preset.Preset;
import ru.gml.gmlgetout.preset.PresetService;
import ru.gml.gmlgetout.preset.PresetStore;
import ru.gml.gmlgetout.ui.widgets.Ui;
import ru.gml.gmlgetout.util.Executor;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * Installable preset browser. Presets are plain JSON files; they can be built into the mod, dropped into
 * config/gmlgetout/presets, or downloaded from a GitHub raw index. One preset is active at a time, but any number
 * can be installed and switched instantly.
 */
public final class GmlPresetsScreen extends GmlScreen {
    private PresetList list;
    private EditBox sourceField;
    private Button applyButton;
    private Button exportButton;
    private Button packetsButton;
    private Button folderButton;
    private Button addSourceButton;
    private Button refreshButton;
    private final List<Preset> presets = new ArrayList<>();
    private PresetStore.ActiveState activeState = PresetStore.ActiveState.empty();
    private boolean busy;

    public GmlPresetsScreen(Screen parent) {
        super(Component.translatable("gmlgetout.screen.presets"), parent);
    }

    @Override
    protected void init() {
        int listTop = 34;
        int listHeight = Math.max(72, height - listTop - 78);
        list = new PresetList(minecraft, width, listHeight, listTop, 38);
        addRenderableWidget(list);

        int sourceY = height - 74;
        int buttonWidth = Math.min(92, Math.max(64, (width - 24) / 4));
        sourceField = Ui.field(font, 8, sourceY, Math.max(80, width - 8 - 8 - 2 * buttonWidth - 8), 20,
                "", 2048);
        addSourceButton = Ui.button(Component.translatable("gmlgetout.presets.add_source"), width - 8 - 2 * buttonWidth - 4,
                sourceY, buttonWidth, 20, ignored -> promptAddSource());
        refreshButton = Ui.button(Component.translatable("gmlgetout.presets.refresh"), width - 8 - buttonWidth,
                sourceY, buttonWidth, 20, ignored -> refreshSources());
        addRenderableWidget(sourceField);
        addRenderableWidget(addSourceButton);
        addRenderableWidget(refreshButton);

        int bottom = height - 52;
        int gap = 4;
        int bottomWidth = Math.max(52, (width - 16 - gap * 4) / 5);
        applyButton = addRenderableWidget(Ui.button(Component.translatable("gmlgetout.presets.apply"), 8, bottom,
                bottomWidth, 20, ignored -> confirmApply()));
        exportButton = addRenderableWidget(Ui.button(Component.translatable("gmlgetout.presets.export"), 8 + bottomWidth + gap,
                bottom, bottomWidth, 20, ignored -> promptExport()));
        packetsButton = addRenderableWidget(Ui.button(Component.translatable("gmlgetout.presets.packets"),
                8 + 2 * (bottomWidth + gap), bottom, bottomWidth, 20,
                ignored -> minecraft.setScreen(new GmlPacketsScreen(this))));
        folderButton = addRenderableWidget(Ui.button(Component.translatable("gmlgetout.presets.folder"),
                8 + 3 * (bottomWidth + gap), bottom, bottomWidth, 20, ignored -> openPresetFolder()));
        addRenderableWidget(Ui.button(Component.translatable("gmlgetout.common.done"), 8 + 4 * (bottomWidth + gap),
                bottom, bottomWidth, 20, ignored -> onClose()));

        reloadList(null, true);
    }

    private PresetService service() {
        return GmlBridge.get().presets();
    }

    private void reloadList(String selectId, boolean resetScroll) {
        PresetService service = service();
        if (service == null) {
            setStatus(Component.translatable("gmlgetout.error.not_initialized").getString(), true);
            return;
        }
        PresetStore.LoadResult loaded = service.loadAll();
        presets.clear();
        presets.addAll(loaded.presets());
        activeState = service.activeState();
        String wanted = selectId;
        if ((wanted == null || wanted.isBlank()) && activeState.valid()) {
            wanted = activeState.id();
        }
        list.setPresets(presets, wanted, resetScroll);
        if (!loaded.errors().isEmpty()) {
            setStatus(loaded.errors().get(0), true);
        } else if (presets.isEmpty()) {
            setStatus(Component.translatable("gmlgetout.presets.empty").getString(), Ui.COLOR_WARN);
        }
        updateButtons();
    }

    private void updateButtons() {
        boolean hasSelection = selected() != null;
        boolean enabled = !busy && service() != null;
        applyButton.active = enabled && hasSelection;
        exportButton.active = enabled;
        packetsButton.active = enabled;
        folderButton.active = enabled;
        addSourceButton.active = enabled;
        refreshButton.active = enabled;
        sourceField.setEditable(enabled);
    }

    private void setBusy(boolean value) {
        busy = value;
        updateButtons();
    }

    private Preset selected() {
        if (list == null) {
            return null;
        }
        PresetList.Entry entry = list.getSelected();
        return entry == null ? null : entry.preset;
    }

    private void confirmApply() {
        Preset preset = selected();
        if (preset == null) {
            setStatus(Component.translatable("gmlgetout.presets.select").getString(), true);
            return;
        }
        String baseUrl = stringValue(preset.values(), "backend.baseUrl");
        String signature;
        try {
            if (preset.hasPackets()) {
                PacketRules rules = PacketRules.fromJson(preset.packets());
                signature = rules.signature().enabled() ? rules.signatureSummary()
                        : Component.translatable("gmlgetout.presets.signature_off").getString();
            } else {
                signature = Component.translatable("gmlgetout.presets.signature_off").getString();
            }
        } catch (RuntimeException e) {
            signature = "invalid";
        }
        String message = Component.translatable("gmlgetout.presets.confirm", preset.name(),
                baseUrl.isBlank() ? Component.translatable("gmlgetout.presets.no_server").getString() : baseUrl,
                signature).getString()
                + (preset.reset() ? "\n" + Component.translatable("gmlgetout.presets.reset_note").getString() : "");
        minecraft.setScreen(new ConfirmScreen(confirmed -> {
            minecraft.setScreen(this);
            if (confirmed) {
                applyPreset(preset);
            }
        }, Component.translatable("gmlgetout.screen.presets"), Component.literal(message),
                Component.translatable("gmlgetout.common.yes"), Component.translatable("gmlgetout.common.no")));
    }

    private void applyPreset(Preset preset) {
        PresetService service = service();
        if (service == null || busy) {
            return;
        }
        setBusy(true);
        setStatus(Component.translatable("gmlgetout.presets.applying").getString(), Ui.COLOR_ACCENT);
        CompletableFuture.supplyAsync(() -> service.apply(preset), Executor.api())
                .whenComplete((result, error) -> client(() -> {
                    setBusy(false);
                    if (error != null) {
                        setStatus(message(error), true);
                        return;
                    }
                    if (!result.success()) {
                        setStatus(String.join("; ", result.errors()), true);
                        return;
                    }
                    String reloadError = GmlBridge.get().lastError();
                    if (reloadError != null && !reloadError.isBlank()) {
                        setStatus(Component.translatable("gmlgetout.presets.applied", preset.name()).getString()
                                + "\n" + reloadError, true);
                        reloadList(preset.id(), false);
                        return;
                    }
                    StringBuilder status = new StringBuilder(Component.translatable("gmlgetout.presets.applied",
                            preset.name()).getString());
                    if (!result.warnings().isEmpty()) {
                        status.append('\n').append(String.join("; ", result.warnings()));
                    }
                    if (GmlBridge.get().restartRequired()) {
                        status.append(" ").append(Component.translatable("gmlgetout.presets.restart").getString());
                        setStatus(status.toString(), Ui.COLOR_WARN);
                    } else {
                        setStatus(status.toString(), false);
                    }
                    reloadList(preset.id(), false);
                }));
    }

    private void promptAddSource() {
        if (busy) {
            return;
        }
        minecraft.setScreen(new GmlPromptScreen(this,
                Component.translatable("gmlgetout.presets.add_source"),
                Component.translatable("gmlgetout.presets.source_label"),
                Component.translatable("gmlgetout.presets.source_hint"),
                sourceField.getValue(),
                null, false,
                result -> {
                    if (!result.text().isBlank()) {
                        addSource(result.text());
                    }
                }));
    }

    private void addSource(String url) {
        PresetService service = service();
        if (service == null) {
            return;
        }
        Preset current = selected();
        String selectedId = current == null ? null : current.id();
        setBusy(true);
        setStatus(Component.translatable("gmlgetout.presets.source_adding").getString(), Ui.COLOR_ACCENT);
        CompletableFuture.runAsync(() -> service.store().addSource(url, null), Executor.api())
                .thenCompose(ignored -> service.refreshAsync(true))
                .whenComplete((result, error) -> client(() -> {
                    setBusy(false);
                    if (error != null) {
                        setStatus(message(error), true);
                        return;
                    }
                    setStatus(refreshStatus(result), result.errors().isEmpty());
                    sourceField.setValue("");
                    reloadList(selectedId, true);
                }));
    }

    private void refreshSources() {
        PresetService service = service();
        if (service == null || busy) {
            return;
        }
        Preset current = selected();
        String selectedId = current == null ? null : current.id();
        setBusy(true);
        setStatus(Component.translatable("gmlgetout.presets.checking").getString(), Ui.COLOR_ACCENT);
        service.refreshAsync(true).whenComplete((result, error) -> client(() -> {
            setBusy(false);
            if (error != null) {
                setStatus(message(error), true);
                return;
            }
            setStatus(refreshStatus(result), result.errors().isEmpty());
            reloadList(selectedId, false);
        }));
    }

    private static String refreshStatus(PresetStore.RefreshResult result) {
        String base = Component.translatable("gmlgetout.presets.refreshed", result.sourcesChecked(),
                result.presetsUpdated()).getString();
        if (!result.errors().isEmpty()) {
            return base + " | " + String.join("; ", result.errors());
        }
        return base;
    }

    private void promptExport() {
        if (busy) {
            return;
        }
        Preset selected = selected();
        String initial = selected == null ? "my-preset" : selected.id();
        minecraft.setScreen(new GmlPromptScreen(this,
                Component.translatable("gmlgetout.presets.export"),
                Component.translatable("gmlgetout.presets.export_label"),
                Component.translatable("gmlgetout.presets.export_hint"),
                initial,
                Component.translatable("gmlgetout.presets.export_secrets"),
                true,
                result -> {
                    String id = Preset.sanitizeId(result.text());
                    if (id.isBlank()) {
                        setStatus(Component.translatable("gmlgetout.presets.export_empty").getString(), true);
                        return;
                    }
                    exportCurrent(id, result.text(), result.checked());
                }));
    }

    private void exportCurrent(String id, String name, boolean includeSecrets) {
        PresetService service = service();
        if (service == null) {
            return;
        }
        setBusy(true);
        setStatus(Component.translatable("gmlgetout.presets.exporting").getString(), Ui.COLOR_ACCENT);
        CompletableFuture.supplyAsync(() -> {
            try {
                return service.exportCurrent(id, name, "", includeSecrets);
            } catch (Exception e) {
                throw new java.util.concurrent.CompletionException(e);
            }
        }, Executor.api()).whenComplete((path, error) -> client(() -> {
            setBusy(false);
            if (error != null) {
                setStatus(message(error), true);
                return;
            }
            if (includeSecrets) {
                setStatus(Component.translatable("gmlgetout.presets.exported_secrets", path.toString()).getString(),
                        Ui.COLOR_WARN);
            } else {
                setStatus(Component.translatable("gmlgetout.presets.exported", path.toString()).getString(), false);
            }
            reloadList(id, true);
        }));
    }

    private void openPresetFolder() {
        PresetService service = service();
        Path folder = service == null ? GmlBridge.get().gameDir().resolve("config/gmlgetout/presets")
                : service.store().presetsDir();
        try {
            Files.createDirectories(folder);
        } catch (Exception ignored) {
        }
        Ui.openFolder(folder);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (sourceField != null && sourceField.isFocused()
                && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
            String value = sourceField.getValue().trim();
            if (!value.isEmpty() && !busy) {
                addSource(value);
            }
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        Preset activePreset = null;
        for (Preset preset : presets) {
            if (activeState.valid() && preset.id().equals(activeState.id())) {
                activePreset = preset;
                break;
            }
        }
        String activeText = activePreset == null
                ? Component.translatable("gmlgetout.presets.active_none").getString()
                : Component.translatable("gmlgetout.presets.active",
                activePreset.name(), activePreset.version()).getString();
        graphics.drawString(font, trim(activeText, width - 120), 8, 22, Ui.COLOR_MUTED, false);
        String count = Component.translatable("gmlgetout.presets.count", presets.size()).getString();
        graphics.drawString(font, count, width - 8 - font.width(count), 22, Ui.COLOR_MUTED, false);
        if (presets.isEmpty()) {
            graphics.drawCenteredString(font, Component.translatable("gmlgetout.presets.empty"), width / 2,
                    height / 2, Ui.COLOR_MUTED);
        }
    }

    private static String stringValue(com.google.gson.JsonObject object, String key) {
        var element = object == null ? null : object.get(key);
        return element != null && element.isJsonPrimitive() ? element.getAsString() : "";
    }

    private static String message(Throwable throwable) {
        Throwable current = throwable;
        while ((current instanceof CompletionException || current instanceof java.util.concurrent.ExecutionException)
                && current.getCause() != null) {
            current = current.getCause();
        }
        return current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage();
    }

    private String trim(String value, int maxWidth) {
        if (value == null) {
            return "";
        }
        if (font.width(value) <= maxWidth) {
            return value;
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

    private final class PresetList extends ObjectSelectionList<PresetList.Entry> {
        PresetList(Minecraft minecraft, int width, int height, int y, int itemHeight) {
            super(minecraft, width, height, y, itemHeight);
        }

        void setPresets(List<Preset> values, String selectId, boolean resetScroll) {
            clearEntries();
            Entry selected = null;
            for (Preset preset : values) {
                Entry entry = new Entry(preset);
                addEntry(entry);
                if (selectId != null && preset.id().equals(selectId)) {
                    selected = entry;
                }
            }
            setSelected(selected);
            if (resetScroll) {
                setScrollAmount(0);
            }
        }

        @Override
        public int getRowWidth() {
            return Math.max(160, width - 40);
        }

        final class Entry extends ObjectSelectionList.Entry<Entry> {
            final Preset preset;

            Entry(Preset preset) {
                this.preset = preset;
            }

            @Override
            public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
                               int mouseX, int mouseY, boolean hovered, float partialTick) {
                boolean activePreset = activeState.valid() && preset.id().equals(activeState.id());
                boolean update = activePreset && activeState.version() != null && !activeState.version().isBlank()
                        && !activeState.version().equals(preset.version());
                String badge;
                int badgeColor;
                if (activePreset) {
                    badge = Component.translatable("gmlgetout.presets.badge.active").getString();
                    badgeColor = Ui.COLOR_OK;
                } else if (update) {
                    badge = Component.translatable("gmlgetout.presets.badge.update").getString();
                    badgeColor = Ui.COLOR_WARN;
                } else if (preset.builtin()) {
                    badge = Component.translatable("gmlgetout.presets.badge.builtin").getString();
                    badgeColor = Ui.COLOR_ACCENT;
                } else if (preset.remote()) {
                    badge = Component.translatable("gmlgetout.presets.badge.remote").getString();
                    badgeColor = 0xC9A7FF;
                } else {
                    badge = Component.translatable("gmlgetout.presets.badge.local").getString();
                    badgeColor = Ui.COLOR_MUTED;
                }
                int badgeWidth = font.width(badge);
                graphics.drawString(font, trim(preset.displayName(), Math.max(40, width - badgeWidth - 12)),
                        left + 2, top + 2, 0xFFFFFF, false);
                graphics.drawString(font, badge, left + width - badgeWidth - 2, top + 2, badgeColor, false);
                String meta = preset.sourceText();
                if (!preset.tags().isEmpty()) {
                    meta += "  ·  " + String.join(", ", preset.tags());
                }
                graphics.drawString(font, trim(meta, width - 4), left + 2, top + 13, Ui.COLOR_MUTED, false);
                String description = preset.description() == null || preset.description().isBlank()
                        ? Component.translatable("gmlgetout.presets.no_description").getString()
                        : preset.description().replace('\n', ' ').replace('\r', ' ');
                graphics.drawString(font, trim(description, width - 4), left + 2, top + 24, 0x9AA6B2, false);
                if (hovered) {
                    List<Component> tooltip = new ArrayList<>();
                    tooltip.add(Component.literal(preset.name() + "  v" + preset.version()));
                    if (preset.description() != null && !preset.description().isBlank()) {
                        tooltip.add(Component.literal(preset.description()));
                    }
                    tooltip.add(Component.literal("id: " + preset.id()));
                    if (preset.sourceUrl() != null && !preset.sourceUrl().isBlank()) {
                        tooltip.add(Component.literal(preset.sourceUrl()));
                    }
                    if (preset.hasPackets()) {
                        try {
                            tooltip.add(Component.literal(PacketRules.fromJson(preset.packets()).signatureSummary()));
                        } catch (RuntimeException ignored) {
                        }
                    }
                    graphics.renderComponentTooltip(font, tooltip, mouseX, mouseY);
                }
            }

            @Override
            public boolean mouseClicked(double mouseX, double mouseY, int button) {
                if (button == 0 && isMouseOver(mouseX, mouseY)) {
                    setSelected(this);
                    updateButtons();
                    return true;
                }
                return false;
            }

            @Override
            public Component getNarration() {
                return Component.literal(preset.name() + " " + preset.version() + " " + preset.sourceText());
            }
        }
    }
}
