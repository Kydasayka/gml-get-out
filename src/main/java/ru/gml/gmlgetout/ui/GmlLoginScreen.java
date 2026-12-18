package ru.gml.gmlgetout.ui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import ru.gml.gmlgetout.GmlBridge;
import ru.gml.gmlgetout.auth.GmlAuthService;
import ru.gml.gmlgetout.auth.TokenStore;
import ru.gml.gmlgetout.config.ConfigValidator;
import ru.gml.gmlgetout.config.GmlBridgeConfig;
import ru.gml.gmlgetout.ui.widgets.Ui;
import ru.gml.gmlgetout.util.CancellationToken;
import ru.gml.gmlgetout.util.TimeFormat;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletionException;

/** GML account sign-in, saved session, TOTP, HWID and token expiry. */
public final class GmlLoginScreen extends GmlScreen {
    private EditBox baseUrlField;
    private Button presetsButton;
    private EditBox loginField;
    private EditBox passwordField;
    private EditBox totpField;
    private EditBox tokenField;
    private EditBox customHwidField;
    private Checkbox customHwidCheckbox;
    private Checkbox rememberCheckbox;
    private Button modeButton;
    private Button loginButton;
    private Button savedButton;
    private Button refreshButton;
    private Button logoutButton;
    private Button advancedButton;
    private Button cancelButton;
    private final List<Label> labels = new ArrayList<>();
    private CancellationToken loginToken = new CancellationToken();
    private String expiryText = "";

    /** Login fields share rows: only the label that belongs to the current auth mode may be drawn. */
    private enum LabelKind {
        ALWAYS,
        LOGIN,
        PASSWORD,
        TOTP,
        TOKEN
    }

    public GmlLoginScreen(Screen parent) {
        super(Component.translatable("gmlgetout.screen.login"), parent);
    }

    @Override
    protected void init() {
        labels.clear();
        int left = panelLeft();
        int width = panelWidth();
        int fieldLeft = left + 120;
        int fieldWidth = width - 120;
        int y = 28;
        int row = 18;

        int presetWidth = Math.min(92, Math.max(64, fieldWidth / 3));
        baseUrlField = Ui.field(font, fieldLeft, y, fieldWidth - presetWidth - 4, 18,
                GmlBridgeConfig.BASE_URL.get(), 512);
        presetsButton = Ui.button(Component.translatable("gmlgetout.login.presets"),
                fieldLeft + fieldWidth - presetWidth, y, presetWidth, 18,
                Component.translatable("gmlgetout.login.presets_tooltip"),
                ignored -> minecraft.setScreen(new GmlPresetsScreen(this)));
        labels.add(new Label(Component.translatable("gmlgetout.login.base_url"), left, y + 5, LabelKind.ALWAYS));
        y += row;

        modeButton = Ui.button(modeLabel(), left, y, width, 18, ignored -> cycleMode());
        y += row;

        loginField = Ui.field(font, fieldLeft, y, fieldWidth, 18, "", 128);
        labels.add(new Label(Component.translatable("gmlgetout.login.login"), left, y + 5, LabelKind.LOGIN));
        y += row;

        passwordField = Ui.maskedField(font, fieldLeft, y, fieldWidth, 18, "", 256);
        labels.add(new Label(Component.translatable("gmlgetout.login.password"), left, y + 5, LabelKind.PASSWORD));
        y += row;

        totpField = Ui.maskedField(font, fieldLeft, y, fieldWidth, 18, "", 16);
        labels.add(new Label(Component.translatable("gmlgetout.login.totp"), left, y + 5, LabelKind.TOTP));
        tokenField = Ui.maskedField(font, fieldLeft, y, fieldWidth, 18, "", 4096);
        labels.add(new Label(Component.translatable("gmlgetout.login.access_token"), left, y + 5, LabelKind.TOKEN));
        y += row;

        customHwidCheckbox = Ui.checkbox(Component.translatable("gmlgetout.login.custom_hwid"), font, left, y,
                GmlBridgeConfig.hwidMode().equals("custom"), (box, value) -> {
                    customHwidField.setEditable(value);
                    if (!value && GmlBridgeConfig.hwidMode().equals("custom")) {
                        GmlBridgeConfig.HWID_MODE.set("real");
                    }
                });
        customHwidField = Ui.field(font, fieldLeft, y, fieldWidth, 18, GmlBridgeConfig.CUSTOM_HWID.get(), 256);
        customHwidField.setEditable(GmlBridgeConfig.hwidMode().equals("custom"));
        y += row;

        rememberCheckbox = Ui.checkbox(Component.translatable("gmlgetout.login.remember_device"), font, left, y,
                GmlBridgeConfig.REMEMBER_DEVICE_REQUESTED.get(), (box, value) ->
                        GmlBridgeConfig.REMEMBER_DEVICE_REQUESTED.set(value));
        y += row + 2;

        int buttonWidth = (width - 4) / 2;
        loginButton = Ui.button(Component.translatable("gmlgetout.login.sign_in"), left, y, buttonWidth, 20,
                ignored -> signIn());
        savedButton = Ui.button(Component.translatable("gmlgetout.login.saved_session"), left + buttonWidth + 4, y,
                buttonWidth, 20, ignored -> restoreSaved());
        y += 20;
        int small = (width - 8) / 3;
        refreshButton = Ui.button(Component.translatable("gmlgetout.login.refresh"), left, y, small, 20,
                ignored -> refresh());
        logoutButton = Ui.button(Component.translatable("gmlgetout.login.logout"), left + small + 4, y, small, 20,
                ignored -> logout());
        advancedButton = Ui.button(Component.translatable("gmlgetout.login.advanced"), left + 2 * (small + 4), y,
                small, 20, ignored -> minecraft.setScreen(new GmlSettingsScreen(this)));
        y += 20;
        cancelButton = Ui.button(Component.translatable("gmlgetout.common.cancel"), left, y, width, 20,
                ignored -> onClose());

        addRenderableWidget(baseUrlField);
        addRenderableWidget(presetsButton);
        addRenderableWidget(modeButton);
        addRenderableWidget(loginField);
        addRenderableWidget(passwordField);
        addRenderableWidget(totpField);
        addRenderableWidget(tokenField);
        addRenderableWidget(customHwidCheckbox);
        addRenderableWidget(customHwidField);
        addRenderableWidget(rememberCheckbox);
        addRenderableWidget(loginButton);
        addRenderableWidget(savedButton);
        addRenderableWidget(refreshButton);
        addRenderableWidget(logoutButton);
        addRenderableWidget(advancedButton);
        addRenderableWidget(cancelButton);
        updateModeVisibility();
        updateButtonState();
        updateExpiry();
        if (GmlBridgeConfig.baseUrl().isBlank()) {
            setStatus(Component.translatable("gmlgetout.login.no_preset").getString(), Ui.COLOR_WARN);
        }
    }

    private void cycleMode() {
        String current = GmlBridgeConfig.authMode();
        String next = switch (current) {
            case "password_totp" -> "token_only";
            case "token_only" -> "browser_pkce";
            default -> "password_totp";
        };
        GmlBridgeConfig.AUTH_MODE.set(next);
        modeButton.setMessage(modeLabel());
        updateModeVisibility();
    }

    private Component modeLabel() {
        String mode = GmlBridgeConfig.authMode();
        return Component.translatable("gmlgetout.login.mode", Component.translatable("gmlgetout.login.mode." + mode));
    }

    private void updateModeVisibility() {
        boolean tokenMode = GmlBridgeConfig.authMode().equals("token_only");
        boolean passwordMode = GmlBridgeConfig.authMode().equals("password_totp");
        passwordField.visible = passwordMode;
        totpField.visible = passwordMode;
        tokenField.visible = tokenMode;
        loginField.visible = !tokenMode;
        if (GmlBridgeConfig.authMode().equals("browser_pkce")) {
            setStatus(Component.translatable("gmlgetout.login.browser_hint").getString(), Ui.COLOR_WARN);
        }
    }

    private void updateButtonState() {
        GmlAuthService auth = GmlBridge.get().auth();
        boolean signedIn = auth != null && auth.isSignedIn();
        refreshButton.active = signedIn;
        logoutButton.active = signedIn;
        savedButton.active = auth != null;
        loginButton.active = auth != null;
    }

    private void signIn() {
        GmlAuthService auth = GmlBridge.get().auth();
        if (auth == null) {
            setStatus(Component.translatable("gmlgetout.error.not_initialized").getString(), true);
            return;
        }
        String url = baseUrlField.getValue().trim();
        if (url.isBlank()) {
            setStatus(Component.translatable("gmlgetout.login.no_preset").getString(), true);
            return;
        }
        if (!ConfigValidator.isHttpUrl(url)) {
            setStatus(Component.translatable("gmlgetout.error.invalid_url").getString(), true);
            return;
        }
        GmlBridgeConfig.BASE_URL.set(url);
        if (customHwidCheckbox.selected()) {
            GmlBridgeConfig.HWID_MODE.set("custom");
            GmlBridgeConfig.CUSTOM_HWID.set(customHwidField.getValue());
        } else if (GmlBridgeConfig.hwidMode().equals("custom")) {
            GmlBridgeConfig.HWID_MODE.set("real");
        }
        GmlBridgeConfig.REMEMBER_DEVICE_REQUESTED.set(rememberCheckbox.selected());
        String mode = GmlBridgeConfig.authMode();
        String login = loginField.getValue();
        String password = passwordField.getValue();
        String totp = totpField.getValue();
        String accessToken = tokenField.getValue();
        boolean remember = rememberCheckbox.selected();
        loginToken.cancel();
        loginToken = new CancellationToken();
        CancellationToken token = loginToken;
        setStatus(Component.translatable("gmlgetout.login.working").getString(), Ui.COLOR_ACCENT);
        setBusy(true);
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            GmlBridgeConfig.SPEC.save();
            GmlBridgeConfig.writeBootstrap();
            GmlBridge bridge = GmlBridge.get();
            bridge.reload();
            if (bridge.lastError() != null && !bridge.lastError().isBlank()) {
                throw new IllegalStateException("Unable to apply the backend settings: " + bridge.lastError());
            }
            bridge.machine().invalidate();
        }, ru.gml.gmlgetout.util.Executor.api()).thenCompose(ignored -> {
            GmlAuthService current = GmlBridge.get().auth();
            return switch (mode) {
                case "token_only" -> current.tokenOnly(accessToken, token);
                case "password_totp" -> current.login(login, password, totp, remember, token);
                default -> java.util.concurrent.CompletableFuture.<GmlAuthService.LoginResult>failedFuture(
                        new IllegalStateException(Component.translatable("gmlgetout.login.browser_hint").getString()));
            };
        }).whenComplete((result, error) -> client(() -> {
            setBusy(false);
            if (error != null) {
                setStatus(errorText(error), true);
                return;
            }
            passwordField.setValue("");
            totpField.setValue("");
            tokenField.setValue("");
            setStatus(Component.translatable("gmlgetout.login.success", result.session().login == null ? ""
                    : result.session().login).getString(), false);
            updateButtonState();
            updateExpiry();
            if (!GmlBridgeConfig.AUTO_CREATE_GAME_SESSION.get() || !GmlBridgeConfig.REQUIRE_GAME_SESSION.get()) {
                return;
            }
            GmlBridge.get().session().ensureGameSession(false, CancellationToken.none())
                    .whenComplete((session, sessionError) -> client(() -> {
                        if (sessionError != null) {
                            setStatus(Component.translatable("gmlgetout.login.signed_in_no_session_detail",
                                    errorText(sessionError)).getString(), Ui.COLOR_WARN);
                        } else {
                            setStatus(Component.translatable("gmlgetout.login.success_with_session").getString(), false);
                        }
                    }));
        }));
    }

    private void restoreSaved() {
        GmlAuthService auth = GmlBridge.get().auth();
        if (auth == null) {
            return;
        }
        if (GmlBridgeConfig.baseUrl().isBlank()) {
            setStatus(Component.translatable("gmlgetout.login.no_preset").getString(), true);
            return;
        }
        loginToken.cancel();
        loginToken = new CancellationToken();
        setStatus(Component.translatable("gmlgetout.login.restoring").getString(), Ui.COLOR_ACCENT);
        setBusy(true);
        auth.restoreSession(loginToken).whenComplete((ok, error) -> client(() -> {
            setBusy(false);
            if (error != null || !Boolean.TRUE.equals(ok)) {
                setStatus(error == null ? Component.translatable("gmlgetout.login.no_saved_session").getString()
                        : errorText(error), true);
            } else {
                setStatus(Component.translatable("gmlgetout.login.saved_ok").getString(), false);
                if (GmlBridgeConfig.AUTO_CREATE_GAME_SESSION.get() && GmlBridgeConfig.REQUIRE_GAME_SESSION.get()) {
                    GmlBridge.get().session().ensureGameSession(false, CancellationToken.none())
                            .whenComplete((session, sessionError) -> client(() -> {
                                if (sessionError == null) {
                                    setStatus(Component.translatable("gmlgetout.login.success_with_session")
                                            .getString(), false);
                                }
                            }));
                }
            }
            updateButtonState();
            updateExpiry();
        }));
    }

    private void refresh() {
        GmlAuthService auth = GmlBridge.get().auth();
        if (auth == null) {
            return;
        }
        if (GmlBridgeConfig.baseUrl().isBlank()) {
            setStatus(Component.translatable("gmlgetout.login.no_preset").getString(), true);
            return;
        }
        setStatus(Component.translatable("gmlgetout.login.refreshing").getString(), Ui.COLOR_ACCENT);
        auth.refresh().whenComplete((ok, error) -> client(() -> {
            if (error != null || !Boolean.TRUE.equals(ok)) {
                setStatus(Component.translatable("gmlgetout.login.refresh_failed").getString(), true);
            } else {
                setStatus(Component.translatable("gmlgetout.login.refresh_ok").getString(), false);
            }
            updateExpiry();
            updateButtonState();
        }));
    }

    private void logout() {
        GmlAuthService auth = GmlBridge.get().auth();
        if (auth == null) {
            return;
        }
        if (GmlBridgeConfig.baseUrl().isBlank()) {
            setStatus(Component.translatable("gmlgetout.login.no_preset").getString(), true);
            return;
        }
        setStatus(Component.translatable("gmlgetout.login.logging_out").getString(), Ui.COLOR_ACCENT);
        auth.logout().whenComplete((ignored, error) -> client(() -> {
            GmlBridge.get().session().onLogout();
            setStatus(Component.translatable("gmlgetout.login.logged_out").getString(), false);
            updateExpiry();
            updateButtonState();
        }));
    }

    private void setBusy(boolean busy) {
        loginButton.active = !busy;
        savedButton.active = !busy;
        refreshButton.active = !busy && GmlBridge.get().auth() != null && GmlBridge.get().auth().isSignedIn();
        logoutButton.active = !busy && GmlBridge.get().auth() != null && GmlBridge.get().auth().isSignedIn();
    }

    private void updateExpiry() {
        GmlAuthService auth = GmlBridge.get().auth();
        TokenStore.StoredSession current = auth == null ? null : auth.current();
        if (current == null || !GmlBridgeConfig.SHOW_TOKEN_EXPIRY.get()) {
            expiryText = "";
            return;
        }
        expiryText = Component.translatable("gmlgetout.login.expiry",
                current.accessExpiresAt == null ? "?" : TimeFormat.remaining(current.accessExpiresAt),
                current.refreshExpiresAt == null ? "?" : TimeFormat.remaining(current.refreshExpiresAt)).getString();
    }

    private static String errorText(Throwable throwable) {
        Throwable current = throwable;
        while ((current instanceof CompletionException || current instanceof java.util.concurrent.ExecutionException)
                && current.getCause() != null) {
            current = current.getCause();
        }
        if (current instanceof ru.gml.gmlgetout.api.GmlApiException api) {
            return api.userMessage();
        }
        return current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        boolean tokenMode = GmlBridgeConfig.authMode().equals("token_only");
        boolean passwordMode = GmlBridgeConfig.authMode().equals("password_totp");
        for (Label label : labels) {
            boolean visible = switch (label.kind) {
                case ALWAYS -> true;
                case LOGIN -> !tokenMode;
                case PASSWORD, TOTP -> passwordMode;
                case TOKEN -> tokenMode;
            };
            if (visible) {
                Ui.label(graphics, font, label.text, label.x, label.y);
            }
        }
        int infoY = height - 54;
        if (!expiryText.isBlank()) {
            graphics.drawCenteredString(font, Component.literal(expiryText), width / 2, infoY, Ui.COLOR_MUTED);
            infoY += 10;
        }
        if (GmlBridgeConfig.tlsMode().equals("insecure")) {
            graphics.drawCenteredString(font, Component.translatable("gmlgetout.warning.insecure_tls"), width / 2,
                    infoY, Ui.COLOR_ERROR);
        }
        String bridgeError = GmlBridge.get().lastError();
        if (bridgeError != null && !bridgeError.isBlank()) {
            graphics.drawCenteredString(font, Component.literal(trim(bridgeError, width - 20)), width / 2,
                    height - 24, Ui.COLOR_ERROR);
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

    @Override
    public void removed() {
        loginToken.cancel();
        super.removed();
    }

    private record Label(Component text, int x, int y, LabelKind kind) {
    }
}
