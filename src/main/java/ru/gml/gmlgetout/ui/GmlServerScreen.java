package ru.gml.gmlgetout.ui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import ru.gml.gmlgetout.GmlBridge;
import ru.gml.gmlgetout.api.GmlModels;
import ru.gml.gmlgetout.config.GmlBridgeConfig;
import ru.gml.gmlgetout.pack.ManifestView;
import ru.gml.gmlgetout.ui.widgets.Ui;
import ru.gml.gmlgetout.util.CancellationToken;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletionException;

/** Profile selection, game-session creation and quick connect. */
public final class GmlServerScreen extends GmlScreen {
    private EditBox addressField;
    private Button profileButton;
    private Button createButton;
    private Button connectButton;
    private EditBox manifestField;
    private final List<GmlModels.ProfileEntry> profiles = new ArrayList<>();
    private int profileIndex;
    private String details = "";
    private boolean busy;

    public GmlServerScreen(Screen parent) {
        super(Component.translatable("gmlgetout.screen.server"), parent);
    }

    @Override
    protected void init() {
        int left = panelLeft();
        int width = panelWidth();
        profiles.clear();
        profiles.addAll(GmlBridge.get().manifests().profileCache());
        profileIndex = 0;
        String configured = GmlBridgeConfig.GAME_SESSION_PROFILE.get();
        for (int i = 0; i < profiles.size(); i++) {
            if (profiles.get(i).profileSlug != null && profiles.get(i).profileSlug.equalsIgnoreCase(configured)) {
                profileIndex = i;
                break;
            }
        }
        profileButton = Ui.button(profileLabel(), left, 30, width, 20, ignored -> cycleProfile());
        profileButton.active = GmlBridgeConfig.REQUIRE_GAME_SESSION.get();
        addressField = Ui.field(font, left + 110, 56, width - 110, 20, initialAddress(), 256);
        manifestField = Ui.field(font, left, 100, width, 20, "", 1024);
        manifestField.setEditable(false);
        createButton = Ui.button(Component.translatable("gmlgetout.server.create_session"), left, 128,
                (width - 4) / 2, 20, ignored -> createSession());
        createButton.active = GmlBridgeConfig.REQUIRE_GAME_SESSION.get();
        connectButton = Ui.button(Component.translatable("gmlgetout.server.connect"), left + (width - 4) / 2 + 4,
                128, (width - 4) / 2, 20, ignored -> connect());
        addRenderableWidget(profileButton);
        addRenderableWidget(addressField);
        addRenderableWidget(manifestField);
        addRenderableWidget(createButton);
        addRenderableWidget(connectButton);
        int quarter = (width - 12) / 4;
        addRenderableWidget(Ui.button(Component.translatable("gmlgetout.server.pack"), left, 152, quarter, 20,
                ignored -> minecraft.setScreen(new GmlPackScreen(this))));
        addRenderableWidget(Ui.button(Component.translatable("gmlgetout.server.presets"), left + quarter + 4, 152,
                quarter, 20, ignored -> minecraft.setScreen(new GmlPresetsScreen(this))));
        addRenderableWidget(Ui.button(Component.translatable("gmlgetout.server.settings"), left + 2 * (quarter + 4), 152,
                quarter, 20, ignored -> minecraft.setScreen(new GmlSettingsScreen(this))));
        addRenderableWidget(Ui.button(Component.translatable("gmlgetout.server.login"), left + 3 * (quarter + 4), 152,
                quarter, 20, ignored -> minecraft.setScreen(new GmlLoginScreen(this))));
        addRenderableWidget(Ui.button(Component.translatable("gmlgetout.server.copy_address"), left, 174,
                (width - 4) / 2, 20, ignored -> Ui.copy(addressField.getValue())));
        addRenderableWidget(Ui.button(Component.translatable("gmlgetout.common.back"), left + (width - 4) / 2 + 4, 174,
                (width - 4) / 2, 20, ignored -> onClose()));
        if (GmlBridgeConfig.baseUrl().isBlank()) {
            setStatus(Component.translatable("gmlgetout.server.no_preset").getString(), Ui.COLOR_WARN);
        } else if (!GmlBridgeConfig.REQUIRE_GAME_SESSION.get()) {
            setStatus(Component.translatable("gmlgetout.server.no_catalog").getString(), Ui.COLOR_MUTED);
        } else {
            loadCatalog(false);
        }
        refreshDetails();
    }

    private Component profileLabel() {
        if (profiles.isEmpty()) {
            return Component.translatable("gmlgetout.server.profile_none");
        }
        GmlModels.ProfileEntry profile = profiles.get(Math.floorMod(profileIndex, profiles.size()));
        return Component.translatable("gmlgetout.server.profile", profile.displayName == null
                ? profile.profileSlug : profile.displayName);
    }

    private void cycleProfile() {
        if (GmlBridgeConfig.baseUrl().isBlank()) {
            setStatus(Component.translatable("gmlgetout.server.no_preset").getString(), true);
            return;
        }
        if (!GmlBridgeConfig.REQUIRE_GAME_SESSION.get()) {
            setStatus(Component.translatable("gmlgetout.server.no_catalog").getString(), Ui.COLOR_MUTED);
            return;
        }
        if (profiles.isEmpty()) {
            loadCatalog(true);
            return;
        }
        profileIndex = Math.floorMod(profileIndex + 1, profiles.size());
        GmlModels.ProfileEntry profile = profiles.get(profileIndex);
        GmlBridgeConfig.GAME_SESSION_PROFILE.set(profile.profileSlug == null ? "" : profile.profileSlug);
        profileButton.setMessage(profileLabel());
        loadView();
    }

    private void loadCatalog(boolean force) {
        if (!GmlBridgeConfig.REQUIRE_GAME_SESSION.get()) {
            setStatus(Component.translatable("gmlgetout.server.no_catalog").getString(), Ui.COLOR_MUTED);
            return;
        }
        setStatus(Component.translatable("gmlgetout.server.loading_catalog").getString(), Ui.COLOR_ACCENT);
        GmlBridge.get().manifests().catalog(force, CancellationToken.none()).whenComplete((loaded, error) ->
                client(() -> {
                    if (error != null) {
                        setStatus(errorText(error), true);
                        return;
                    }
                    profiles.clear();
                    if (loaded.value().profiles != null) {
                        profiles.addAll(loaded.value().profiles);
                    }
                    profileIndex = Math.max(0, Math.min(profileIndex, profiles.size() - 1));
                    if (profileButton != null) {
                        profileButton.setMessage(profileLabel());
                    }
                    setStatus(Component.translatable("gmlgetout.server.catalog_loaded",
                            profiles.size()).getString(), false);
                    loadView();
                }));
    }

    private void loadView() {
        GmlModels.ProfileEntry profile = profiles.isEmpty() ? null
                : profiles.get(Math.floorMod(profileIndex, profiles.size()));
        if (profile == null || profile.profileSlug == null) {
            return;
        }
        GmlBridge.get().manifests().manifest(profile.profileSlug, false, CancellationToken.none())
                .whenComplete((loaded, error) -> client(() -> {
                    if (error != null) {
                        setStatus(errorText(error), true);
                        return;
                    }
                    ManifestView view = new ManifestView(profile, loaded.value(), GmlBridge.get().platform());
                    GmlBridge.get().session().setView(view);
                    GmlBridge.get().session().rebind(GmlBridge.get().manifests());
                    manifestField.setValue(view.manifestId() == null ? "" : view.manifestId());
                    String address = view.serverAddress();
                    if (address != null && !address.isBlank()) {
                        addressField.setValue(address);
                    }
                    refreshDetails();
                }));
    }

    private void createSession() {
        if (GmlBridgeConfig.baseUrl().isBlank()) {
            setStatus(Component.translatable("gmlgetout.server.no_preset").getString(), true);
            return;
        }
        if (!GmlBridgeConfig.REQUIRE_GAME_SESSION.get()) {
            setStatus(Component.translatable("gmlgetout.server.no_game_session").getString(), Ui.COLOR_WARN);
            return;
        }
        if (busy) {
            return;
        }
        setBusy(true);
        setStatus(Component.translatable("gmlgetout.server.creating_session").getString(), Ui.COLOR_ACCENT);
        GmlBridge.get().session().ensureGameSession(true, CancellationToken.none())
                .whenComplete((session, error) -> client(() -> {
                    setBusy(false);
                    if (error != null) {
                        setStatus(errorText(error), true);
                    } else {
                        setStatus(Component.translatable("gmlgetout.server.session_ok").getString(), false);
                    }
                    refreshDetails();
                }));
    }

    private void connect() {
        if (GmlBridgeConfig.baseUrl().isBlank()) {
            setStatus(Component.translatable("gmlgetout.server.no_preset").getString(), true);
            return;
        }
        if (busy) {
            return;
        }
        String address = addressField.getValue().trim();
        if (!ServerAddress.isValidAddress(address)) {
            setStatus(Component.translatable("gmlgetout.error.invalid_server_address").getString(), true);
            return;
        }
        GmlBridgeConfig.LAST_SERVER_ADDRESS.set(address);
        GmlBridgeConfig.SPEC.save();
        setBusy(true);
        if (!GmlBridgeConfig.REQUIRE_GAME_SESSION.get()) {
            setBusy(false);
            ConnectScreen.startConnecting(this, minecraft, ServerAddress.parseString(address),
                    new ServerData("GML", address, ServerData.Type.OTHER), false, null);
            return;
        }
        setStatus(Component.translatable("gmlgetout.server.preparing").getString(), Ui.COLOR_ACCENT);
        GmlBridge.get().session().ensureGameSession(false, CancellationToken.none())
                .whenComplete((session, error) -> client(() -> {
                    setBusy(false);
                    if (error != null) {
                        setStatus(errorText(error), true);
                        return;
                    }
                    ConnectScreen.startConnecting(this, minecraft, ServerAddress.parseString(address),
                            new ServerData("GML", address, ServerData.Type.OTHER), false, null);
                }));
    }

    private void refreshDetails() {
        StringBuilder builder = new StringBuilder();
        builder.append(GmlBridge.get().session().summaryLine());
        var status = GmlBridge.get().session().safeStatus();
        if (status.get("profile") != null && !status.get("profile").isBlank()) {
            builder.append(" | ").append(status.get("profile"));
        }
        if (GmlBridge.get().bridgeUrl() != null && !GmlBridge.get().bridgeUrl().isBlank()) {
            builder.append(" | authlib ").append(GmlBridge.get().bridgeUrl());
            if (!GmlBridge.get().authlibWasEarly()) {
                builder.append(" (javaagent/restart)");
            }
        }
        details = builder.toString();
    }

    private String initialAddress() {
        String configured = GmlBridgeConfig.LAST_SERVER_ADDRESS.get();
        if (configured != null && !configured.isBlank()) {
            return configured;
        }
        return "localhost:25565";
    }

    private void setBusy(boolean value) {
        busy = value;
        createButton.active = !value && GmlBridgeConfig.REQUIRE_GAME_SESSION.get();
        connectButton.active = !value;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = panelLeft();
        Ui.label(graphics, font, Component.translatable("gmlgetout.server.address"), left, 62);
        Ui.label(graphics, font, Component.translatable("gmlgetout.server.manifest"), left, 88);
        Ui.label(graphics, font, Component.literal(details), left, 200, Ui.COLOR_MUTED);
        Ui.label(graphics, font, Component.translatable("gmlgetout.server.restart_note"), left, 212, Ui.COLOR_WARN);
    }

    private static String errorText(Throwable throwable) {
        Throwable current = throwable;
        while ((current instanceof CompletionException || current instanceof java.util.concurrent.ExecutionException)
                && current.getCause() != null) {
            current = current.getCause();
        }
        return current instanceof ru.gml.gmlgetout.api.GmlApiException api ? api.userMessage()
                : current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage();
    }
}
