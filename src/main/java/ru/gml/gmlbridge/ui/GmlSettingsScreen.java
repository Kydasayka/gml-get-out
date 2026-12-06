package ru.gml.gmlbridge.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import ru.gml.gmlbridge.GmlBridge;
import ru.gml.gmlbridge.config.ConfigEntry;
import ru.gml.gmlbridge.config.ConfigIO;
import ru.gml.gmlbridge.config.ConfigValidator;
import ru.gml.gmlbridge.config.GmlBridgeConfig;
import ru.gml.gmlbridge.ui.widgets.Ui;
import ru.gml.gmlbridge.util.Http;

import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletionException;

/** Generic, scrollable editor for every ModConfigSpec entry, grouped by category. */
public class GmlSettingsScreen extends GmlScreen {
    private enum Category {
        BACKEND("backend"),
        AUTH("auth"),
        AUTHLIB("authlib"),
        SKINS("skins"),
        DOWNLOADS("downloads"),
        UI("ui"),
        ADVANCED("advanced"),
        SECURITY("security");

        final String id;

        Category(String id) {
            this.id = id;
        }
    }

    private Category category = Category.BACKEND;
    private final List<Button> categoryButtons = new ArrayList<>();
    private SettingsList list;
    private EditBox fileField;
    private Button exportButton;
    private Button importButton;
    private Button testButton;
    private Button resetButton;
    private Button debugButton;
    private Button runtimeButton;

    public GmlSettingsScreen(Screen parent) {
        super(Component.translatable("gmlbridge.screen.settings"), parent);
    }

    @Override
    protected void init() {
        categoryButtons.clear();
        int top = 26;
        int columns = 4;
        int buttonWidth = (width - 16 - (columns - 1) * 4) / columns;
        Category[] categories = Category.values();
        for (int i = 0; i < categories.length; i++) {
            Category value = categories[i];
            int row = i / columns;
            int col = i % columns;
            Button button = Ui.button(Component.translatable("gmlbridge.settings.category." + value.id),
                    8 + col * (buttonWidth + 4), top + row * 22, buttonWidth, 20,
                    ignored -> {
                        category = value;
                        rebuildList();
                        updateCategoryButtons();
                    });
            categoryButtons.add(button);
            addRenderableWidget(button);
        }
        int listTop = top + 2 * 22 + 4;
        int listHeight = Math.max(60, height - listTop - 78);
        list = new SettingsList(minecraft, width, listHeight, listTop, 28);
        addRenderableWidget(list);
        fileField = Ui.field(font, 8, height - 66, Math.max(120, width - 300), 18,
                GmlBridgeConfig.configDir().resolve("config-export.json").toString(), 512);
        exportButton = Ui.button(Component.translatable("gmlbridge.settings.export"), width - 286, height - 66, 90,
                20, ignored -> exportConfig());
        importButton = Ui.button(Component.translatable("gmlbridge.settings.import"), width - 192, height - 66, 90,
                20, ignored -> importConfig());
        testButton = Ui.button(Component.translatable("gmlbridge.settings.test"), width - 98, height - 66, 90, 20,
                ignored -> testConnection());
        int bottom = height - 42;
        resetButton = Ui.button(Component.translatable("gmlbridge.settings.reset"), 8, bottom, 120, 20,
                ignored -> confirmReset());
        debugButton = Ui.button(Component.translatable("gmlbridge.settings.debug"), 132, bottom, 120, 20,
                ignored -> minecraft.setScreen(new GmlDebugScreen(this)));
        runtimeButton = Ui.button(Component.translatable("gmlbridge.settings.runtime"), 256, bottom, 120, 20,
                ignored -> checkRuntime());
        addRenderableWidget(fileField);
        addRenderableWidget(exportButton);
        addRenderableWidget(importButton);
        addRenderableWidget(testButton);
        addRenderableWidget(resetButton);
        addRenderableWidget(debugButton);
        addRenderableWidget(runtimeButton);
        addRenderableWidget(Ui.button(Component.translatable("gmlbridge.settings.apply"), width - 238, bottom, 110, 20,
                ignored -> saveAndReload()));
        addRenderableWidget(Ui.button(Component.translatable("gmlbridge.common.done"), width - 124, bottom, 116, 20,
                ignored -> {
                    saveAndReload();
                    onClose();
                }));
        debugButton.active = GmlBridgeConfig.SHOW_DEBUG_SCREEN.get();
        updateCategoryButtons();
        rebuildList();
    }

    private void updateCategoryButtons() {
        for (int i = 0; i < categoryButtons.size(); i++) {
            categoryButtons.get(i).active = Category.values()[i] != category;
        }
    }

    private void rebuildList() {
        if (list == null) {
            return;
        }
        list.rebuild(entriesFor(category));
    }

    private List<ConfigEntry> entriesFor(Category value) {
        List<ConfigEntry> result = new ArrayList<>();
        for (ConfigEntry entry : GmlBridgeConfig.entries()) {
            boolean include = switch (value) {
                case BACKEND -> entry.section().equals("backend");
                case AUTH -> entry.section().equals("auth");
                case AUTHLIB -> entry.section().equals("authlib") && !isSkinEntry(entry);
                case SKINS -> isSkinEntry(entry);
                case DOWNLOADS -> entry.section().equals("downloads");
                case UI -> entry.section().equals("ui");
                case ADVANCED -> entry.section().equals("advanced");
                case SECURITY -> entry.section().equals("security");
            };
            if (include) {
                result.add(entry);
            }
        }
        return result;
    }

    private static boolean isSkinEntry(ConfigEntry entry) {
        if (!entry.section().equals("authlib")) {
            return false;
        }
        String key = entry.key().toLowerCase(Locale.ROOT);
        return key.contains("skin") || key.contains("cape") || key.contains("texture") || key.contains("media");
    }

    private void saveAndReload() {
        setStatus(Component.translatable("gmlbridge.settings.applying").getString(), Ui.COLOR_ACCENT);
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            GmlBridgeConfig.SPEC.save();
            GmlBridgeConfig.writeBootstrap();
            GmlBridge.get().reload();
        }, ru.gml.gmlbridge.util.Executor.api()).whenComplete((ignored, error) -> client(() -> {
            if (error != null) {
                setStatus(message(error), true);
                return;
            }
            setStatus(Component.translatable("gmlbridge.settings.applied").getString()
                    + (GmlBridge.get().restartRequired() ? " " + Component.translatable("gmlbridge.settings.restart")
                    .getString() : ""), GmlBridge.get().restartRequired() ? Ui.COLOR_WARN : Ui.COLOR_OK);
        }));
    }

    private void exportConfig() {
        try {
            Path target = pathFromField();
            Path exported = ConfigIO.exportTo(target);
            setStatus(Component.translatable("gmlbridge.settings.exported", exported.toString()).getString(), false);
        } catch (Exception e) {
            setStatus(message(e), true);
        }
    }

    private void importConfig() {
        try {
            Path source = pathFromField();
            if (GmlBridgeConfig.CONFIRM_CONFIG_IMPORT.get()) {
                minecraft.setScreen(new ConfirmScreen(confirmed -> {
                    minecraft.setScreen(this);
                    if (confirmed) {
                        doImport(source);
                    }
                }, Component.translatable("gmlbridge.screen.settings"),
                        Component.translatable("gmlbridge.settings.confirm_import", source.toString()),
                        Component.translatable("gmlbridge.common.yes"), Component.translatable("gmlbridge.common.no")));
            } else {
                doImport(source);
            }
        } catch (Exception e) {
            setStatus(message(e), true);
        }
    }

    private void doImport(Path source) {
        try {
            ConfigIO.ImportResult result = ConfigIO.importFrom(source);
            GmlBridge.get().reload();
            rebuildList();
            setStatus(result.success()
                    ? Component.translatable("gmlbridge.settings.imported", result.applied()).getString()
                    : String.join("; ", result.errors()), result.success());
        } catch (Exception e) {
            setStatus(message(e), true);
        }
    }

    private void confirmReset() {
        minecraft.setScreen(new ConfirmScreen(confirmed -> {
            minecraft.setScreen(this);
            if (confirmed) {
                ConfigIO.resetAll();
                GmlBridge.get().reload();
                rebuildList();
                setStatus(Component.translatable("gmlbridge.settings.reset_done").getString(), false);
            }
        }, Component.translatable("gmlbridge.screen.settings"), Component.translatable("gmlbridge.settings.confirm_reset"),
                Component.translatable("gmlbridge.common.yes"), Component.translatable("gmlbridge.common.no")));
    }

    private void testConnection() {
        setStatus(Component.translatable("gmlbridge.settings.testing").getString(), Ui.COLOR_ACCENT);
        if (GmlBridge.get().http() == null) {
            setStatus(Component.translatable("gmlbridge.error.not_initialized").getString(), true);
            return;
        }
        String base = GmlBridgeConfig.baseUrl();
        if (!ConfigValidator.isHttpUrl(base)) {
            setStatus(Component.translatable("gmlbridge.error.invalid_url").getString(), true);
            return;
        }
        Map<String, String> headers = Map.of("User-Agent", GmlBridgeConfig.USER_AGENT.get(), "Accept", "application/json");
        GmlBridge.get().http().send(Http.Request.get(URI.create(base + "/"), headers, Duration.ofSeconds(10)))
                .whenComplete((response, error) -> client(() -> {
                    if (error != null) {
                        setStatus(Component.translatable("gmlbridge.settings.test_failed", message(error)).getString(),
                                true);
                    } else {
                        setStatus(Component.translatable("gmlbridge.settings.test_ok", response.status()).getString(),
                                response.status() < 500);
                    }
                }));
    }

    private void checkRuntime() {
        if (GmlBridge.get().manifests() == null || GmlBridge.get().runtimes() == null) {
            setStatus(Component.translatable("gmlbridge.error.not_initialized").getString(), true);
            return;
        }
        setStatus(Component.translatable("gmlbridge.settings.runtime_checking").getString(), Ui.COLOR_ACCENT);
        var token = ru.gml.gmlbridge.util.CancellationToken.none();
        GmlBridge.get().manifests().resolveView(false, token).thenCompose(view ->
                        GmlBridge.get().runtimes().fetch(view, GmlBridge.get().platform(), token))
                .whenComplete((payload, error) -> client(() -> {
                    if (error != null) {
                        setStatus(message(error), true);
                        return;
                    }
                    ru.gml.gmlbridge.api.GmlModels.JavaRuntimeOption option = chooseRuntime(payload);
                    if (option == null) {
                        setStatus(Component.translatable("gmlbridge.settings.runtime_missing").getString(), true);
                        return;
                    }
                    var installed = GmlBridge.get().runtimes().installed(option);
                    if (installed.isPresent()) {
                        setStatus(Component.translatable("gmlbridge.settings.runtime_available",
                                installed.get().toString()).getString(), false);
                        return;
                    }
                    minecraft.setScreen(new ConfirmScreen(confirmed -> {
                        minecraft.setScreen(this);
                        if (!confirmed) {
                            return;
                        }
                        setStatus(Component.translatable("gmlbridge.settings.runtime_downloading").getString(),
                                Ui.COLOR_ACCENT);
                        GmlBridge.get().runtimes().download(option, token).whenComplete((path, downloadError) ->
                                client(() -> {
                                    if (downloadError != null) {
                                        setStatus(message(downloadError), true);
                                    } else {
                                        setStatus(Component.translatable("gmlbridge.settings.runtime_available",
                                                path.resolve(option.packageInfo.executableRelativePath == null
                                                        ? "bin/java" : option.packageInfo.executableRelativePath)
                                                        .toString()).getString(), false);
                                    }
                                }));
                    }, Component.translatable("gmlbridge.screen.settings"),
                            Component.translatable("gmlbridge.settings.runtime_confirm", option.version),
                            Component.translatable("gmlbridge.common.yes"), Component.translatable("gmlbridge.common.no")));
                }));
    }

    private static ru.gml.gmlbridge.api.GmlModels.JavaRuntimeOption chooseRuntime(
            ru.gml.gmlbridge.api.GmlModels.JavaRuntimeManifestPayload payload) {
        if (payload == null || payload.options == null || payload.options.isEmpty()) {
            return null;
        }
        if (payload.recommendedRuntimeKey != null) {
            for (var option : payload.options) {
                if (option.runtimeKey != null && option.runtimeKey.equalsIgnoreCase(payload.recommendedRuntimeKey)) {
                    return option;
                }
            }
        }
        return payload.options.get(0);
    }

    private Path pathFromField() {
        Path path = Path.of(fileField.getValue().trim());
        return path.isAbsolute() ? path : GmlBridgeConfig.gameDir().resolve(path);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        if (GmlBridgeConfig.tlsMode().equals("insecure")) {
            graphics.drawString(font, Component.translatable("gmlbridge.warning.insecure_tls"), 8, height - 78,
                    Ui.COLOR_ERROR, false);
        }
        if (GmlBridge.get().restartRequired()) {
            graphics.drawString(font, Component.translatable("gmlbridge.settings.restart"), Math.max(8, width - 220),
                    height - 78, Ui.COLOR_WARN, false);
        }
    }

    @Override
    public void onClose() {
        saveAndReload();
        super.onClose();
    }

    private static String message(Throwable throwable) {
        Throwable current = throwable;
        while ((current instanceof CompletionException || current instanceof java.util.concurrent.ExecutionException)
                && current.getCause() != null) {
            current = current.getCause();
        }
        return current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage();
    }

    private final class SettingsList extends ContainerObjectSelectionList<SettingsList.Entry> {
        SettingsList(Minecraft minecraft, int width, int height, int y, int itemHeight) {
            super(minecraft, width, height, y, itemHeight);
        }

        void rebuild(List<ConfigEntry> entries) {
            clearEntries();
            for (ConfigEntry entry : entries) {
                addEntry(new Entry(entry));
            }
            setScrollAmount(0);
        }

        @Override
        public int getRowWidth() {
            return Math.max(200, width - 40);
        }

        final class Entry extends ContainerObjectSelectionList.Entry<Entry> {
            final ConfigEntry config;
            final EditBox field;
            final Checkbox checkbox;
            final Button reset;

            Entry(ConfigEntry config) {
                this.config = config;
                if (config.kind() == ConfigEntry.Kind.BOOLEAN) {
                    this.field = null;
                    this.checkbox = Checkbox.builder(Component.empty(), font).pos(0, 0)
                            .selected(config.asBoolean())
                            .onValueChange((box, value) -> {
                                config.setBoolean(value);
                                setStatus(Component.translatable("gmlbridge.settings.unsaved").getString(), Ui.COLOR_WARN);
                            }).build();
                } else if (config.kind() == ConfigEntry.Kind.INTEGER) {
                    this.checkbox = null;
                    this.field = Ui.field(font, 0, 0, 100, 18, String.valueOf(config.asInt()), 12);
                    this.field.setFilter(value -> value.isEmpty() || value.matches("-?\\d{0,9}"));
                    this.field.setResponder(value -> {
                        try {
                            int parsed = Integer.parseInt(value);
                            config.setInteger(parsed);
                            setStatus(Component.translatable("gmlbridge.settings.unsaved").getString(), Ui.COLOR_WARN);
                        } catch (NumberFormatException ignored) {
                        }
                    });
                } else {
                    this.checkbox = null;
                    boolean masked = config.kind() == ConfigEntry.Kind.SECRET;
                    this.field = masked ? Ui.maskedField(font, 0, 0, 160, 18, config.asText(), 4096)
                            : Ui.field(font, 0, 0, 160, 18, config.asText(), 8192);
                    this.field.setResponder(value -> {
                        config.setText(value);
                        setStatus(Component.translatable("gmlbridge.settings.unsaved").getString(), Ui.COLOR_WARN);
                    });
                }
                this.reset = Ui.button(Component.literal("R"), 0, 0, 20, 18, ignored -> {
                    config.reset();
                    if (field != null) {
                        field.setValue(config.asText());
                    }
                    if (checkbox != null) {
                        if (checkbox.selected() != config.asBoolean()) {
                            checkbox.onPress();
                        }
                    }
                    setStatus(Component.translatable("gmlbridge.settings.reset_entry").getString(), Ui.COLOR_WARN);
                });
            }

            @Override
            public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
                               int mouseX, int mouseY, boolean hovered, float partialTick) {
                Component label = Ui.configLabel(config);
                graphics.drawString(font, trim(label.getString(), Math.max(60, width - 250)), left, top + 5,
                        Ui.COLOR_TEXT, false);
                int controlX = left + width - 200;
                if (field != null) {
                    field.setX(controlX);
                    field.setY(top + 5);
                    field.setWidth(150);
                    field.render(graphics, mouseX, mouseY, partialTick);
                } else if (checkbox != null) {
                    checkbox.setX(controlX);
                    checkbox.setY(top + 3);
                    checkbox.render(graphics, mouseX, mouseY, partialTick);
                }
                reset.setX(left + width - 42);
                reset.setY(top + 5);
                reset.render(graphics, mouseX, mouseY, partialTick);
                if (mouseX >= left && mouseX <= left + width && mouseY >= top && mouseY <= top + height) {
                    graphics.renderTooltip(font, Component.literal(config.key() + "\n" + config.comment()), mouseX, mouseY);
                }
            }

            @Override
            public List<? extends net.minecraft.client.gui.narration.NarratableEntry> narratables() {
                if (field != null) {
                    return List.of(field, reset);
                }
                return List.of(checkbox, reset);
            }

            @Override
            public List<? extends net.minecraft.client.gui.components.events.GuiEventListener> children() {
                if (field != null) {
                    return List.of(field, reset);
                }
                return List.of(checkbox, reset);
            }
        }
    }

    private String trim(String value, int maxWidth) {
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
}
