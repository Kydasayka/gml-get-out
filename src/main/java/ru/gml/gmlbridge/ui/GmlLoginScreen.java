package ru.gml.gmlbridge.ui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import ru.gml.gmlbridge.GmlBridge;
import ru.gml.gmlbridge.auth.GmlAuthService;
import ru.gml.gmlbridge.auth.TokenStore;
import ru.gml.gmlbridge.config.ConfigValidator;
import ru.gml.gmlbridge.config.GmlBridgeConfig;
import ru.gml.gmlbridge.ui.widgets.Ui;
import ru.gml.gmlbridge.util.CancellationToken;
import ru.gml.gmlbridge.util.TimeFormat;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletionException;

/** GML account sign-in, saved session, TOTP, HWID and token expiry. */
public final class GmlLoginScreen extends GmlScreen {
    private EditBox baseUrlField;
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

    public GmlLoginScreen(Screen parent) {
        super(Component.translatable("gmlbridge.screen.login"), parent);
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

        baseUrlField = Ui.field(font, fieldLeft, y, fieldWidth, 18, GmlBridgeConfig.BASE_URL.get(), 512);
        labels.add(new Label(Component.translatable("gmlbridge.login.base_url"), left, y + 5));
        y += row;

        modeButton = Ui.button(modeLabel(), left, y, width, 18, ignored -> cycleMode());
        y += row;

        loginField = Ui.field(font, fieldLeft, y, fieldWidth, 18, "", 128);
        labels.add(new Label(Component.translatable("gmlbridge.login.login"), left, y + 5));
        y += row;

        passwordField = Ui.maskedField(font, fieldLeft, y, fieldWidth, 18, "", 256);
        labels.add(new Label(Component.translatable("gmlbridge.login.password"), left, y + 5));
        y += row;

        totpField = Ui.maskedField(font, fieldLeft, y, fieldWidth, 18, "", 16);
        labels.add(new Label(Component.translatable("gmlbridge.login.totp"), left, y + 5));
        tokenField = Ui.maskedField(font, fieldLeft, y, fieldWidth, 18, "", 4096);
        labels.add(new Label(Component.translatable("gmlbridge.login.access_token"), left, y + 5));
        y += row;

        customHwidCheckbox = Ui.checkbox(Component.translatable("gmlbridge.login.custom_hwid"), font, left, y,
                GmlBridgeConfig.hwidMode().equals("custom"), (box, value) -> {
                    customHwidField.setEditable(value);
                    if (!value && GmlBridgeConfig.hwidMode().equals("custom")) {
                        GmlBridgeConfig.HWID_MODE.set("real");
                    }
                });
        customHwidField = Ui.field(font, fieldLeft, y, fieldWidth, 18, GmlBridgeConfig.CUSTOM_HWID.get(), 256);
        customHwidField.setEditable(GmlBridgeConfig.hwidMode().equals("custom"));
        y += row;

        rememberCheckbox = Ui.checkbox(Component.translatable("gmlbridge.login.remember_device"), font, left, y,
                GmlBridgeConfig.REMEMBER_DEVICE_REQUESTED.get(), (box, value) ->
                        GmlBridgeConfig.REMEMBER_DEVICE_REQUESTED.set(value));
        y += row + 2;

        int buttonWidth = (width - 4) / 2;
        loginButton = Ui.button(Component.translatable("gmlbridge.login.sign_in"), left, y, buttonWidth, 20,
                ignored -> signIn());
        savedButton = Ui.button(Component.translatable("gmlbridge.login.saved_session"), left + buttonWidth + 4, y,
                buttonWidth, 20, ignored -> restoreSaved());
        y += 20;
        int small = (width - 8) / 3;
        refreshButton = Ui.button(Component.translatable("gmlbridge.login.refresh"), left, y, small, 20,
                ignored -> refresh());
        logoutButton = Ui.button(Component.translatable("gmlbridge.login.logout"), left + small + 4, y, small, 20,
                ignored -> logout());
        advancedButton = Ui.button(Component.translatable("gmlbridge.login.advanced"), left + 2 * (small + 4), y,
                small, 20, ignored -> minecraft.setScreen(new GmlSettingsScreen(this)));
        y += 20;
        cancelButton = Ui.button(Component.translatable("gmlbridge.common.cancel"), left, y, width, 20,
                ignored -> onClose());

        addRenderableWidget(baseUrlField);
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
        return Component.translatable("gmlbridge.login.mode", Component.translatable("gmlbridge.login.mode." + mode));
    }

    private void updateModeVisibility() {
        boolean tokenMode = GmlBridgeConfig.authMode().equals("token_only");
        boolean passwordMode = GmlBridgeConfig.authMode().equals("password_totp");
        passwordField.visible = passwordMode;
        totpField.visible = passwordMode;
        tokenField.visible = tokenMode;
        loginField.visible = !tokenMode;
        if (GmlBridgeConfig.authMode().equals("browser_pkce")) {
            setStatus(Component.translatable("gmlbridge.login.browser_hint").getString(), Ui.COLOR_WARN);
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
            setStatus(Component.translatable("gmlbridge.error.not_initialized").getString(), true);
            return;
        }
        String url = baseUrlField.getValue().trim();
        if (!ConfigValidator.isHttpUrl(url)) {
            setStatus(Component.translatable("gmlbridge.error.invalid_url").getString(), true);
            return;
        }
        GmlBridgeConfig.BASE_URL.set(url);
        GmlBridgeConfig.HWID_MODE.set(customHwidCheckbox.selected() ? "custom" : "real");
        if (customHwidCheckbox.selected()) {
            GmlBridgeConfig.CUSTOM_HWID.set(customHwidField.getValue());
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
        setStatus(Component.translatable("gmlbridge.login.working").getString(), Ui.COLOR_ACCENT);
        setBusy(true);
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            GmlBridgeConfig.SPEC.save();
            GmlBridgeConfig.writeBootstrap();
            GmlBridge.get().reload();
            GmlBridge.get().machine().invalidate();
        }, ru.gml.gmlbridge.util.Executor.api()).thenCompose(ignored -> {
            GmlAuthService current = GmlBridge.get().auth();
            return switch (mode) {
                case "token_only" -> current.tokenOnly(accessToken, token);
                case "password_totp" -> current.login(login, password, totp, remember, token);
                default -> java.util.concurrent.CompletableFuture.<GmlAuthService.LoginResult>failedFuture(
                        new IllegalStateException(Component.translatable("gmlbridge.login.browser_hint").getString()));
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
            setStatus(Component.translatable("gmlbridge.login.success", result.session().login == null ? ""
                    : result.session().login).getString(), false);
            updateButtonState();
            updateExpiry();
            GmlBridge.get().session().ensureGameSession(false, CancellationToken.none())
                    .whenComplete((session, sessionError) -> client(() -> {
                        if (sessionError != null) {
                            setStatus(Component.translatable("gmlbridge.login.signed_in_no_session_detail",
                                    errorText(sessionError)).getString(), Ui.COLOR_WARN);
                        } else {
                            setStatus(Component.translatable("gmlbridge.login.success_with_session").getString(), false);
                        }
                    }));
        }));
    }

    private void restoreSaved() {
        GmlAuthService auth = GmlBridge.get().auth();
        if (auth == null) {
            return;
        }
        loginToken.cancel();
        loginToken = new CancellationToken();
        setStatus(Component.translatable("gmlbridge.login.restoring").getString(), Ui.COLOR_ACCENT);
        setBusy(true);
        auth.restoreSession(loginToken).whenComplete((ok, error) -> client(() -> {
            setBusy(false);
            if (error != null || !Boolean.TRUE.equals(ok)) {
                setStatus(error == null ? Component.translatable("gmlbridge.login.no_saved_session").getString()
                        : errorText(error), true);
            } else {
                setStatus(Component.translatable("gmlbridge.login.saved_ok").getString(), false);
                GmlBridge.get().session().ensureGameSession(false, CancellationToken.none())
                        .whenComplete((session, sessionError) -> client(() -> {
                            if (sessionError == null) {
                                setStatus(Component.translatable("gmlbridge.login.success_with_session").getString(),
                                        false);
                            }
                        }));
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
        setStatus(Component.translatable("gmlbridge.login.refreshing").getString(), Ui.COLOR_ACCENT);
        auth.refresh().whenComplete((ok, error) -> client(() -> {
            if (error != null || !Boolean.TRUE.equals(ok)) {
                setStatus(Component.translatable("gmlbridge.login.refresh_failed").getString(), true);
            } else {
                setStatus(Component.translatable("gmlbridge.login.refresh_ok").getString(), false);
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
        setStatus(Component.translatable("gmlbridge.login.logging_out").getString(), Ui.COLOR_ACCENT);
        auth.logout().whenComplete((ignored, error) -> client(() -> {
            GmlBridge.get().session().onLogout();
            setStatus(Component.translatable("gmlbridge.login.logged_out").getString(), false);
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
        expiryText = Component.translatable("gmlbridge.login.expiry",
                current.accessExpiresAt == null ? "?" : TimeFormat.remaining(current.accessExpiresAt),
                current.refreshExpiresAt == null ? "?" : TimeFormat.remaining(current.refreshExpiresAt)).getString();
    }

    private static String errorText(Throwable throwable) {
        Throwable current = throwable;
        while ((current instanceof CompletionException || current instanceof java.util.concurrent.ExecutionException)
                && current.getCause() != null) {
            current = current.getCause();
        }
        if (current instanceof ru.gml.gmlbridge.api.GmlApiException api) {
            return api.userMessage();
        }
        return current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        for (Label label : labels) {
            Ui.label(graphics, font, label.text, label.x, label.y);
        }
        int infoY = height - 54;
        if (!expiryText.isBlank()) {
            graphics.drawCenteredString(font, Component.literal(expiryText), width / 2, infoY, Ui.COLOR_MUTED);
            infoY += 10;
        }
        if (GmlBridgeConfig.tlsMode().equals("insecure")) {
            graphics.drawCenteredString(font, Component.translatable("gmlbridge.warning.insecure_tls"), width / 2,
                    infoY, Ui.COLOR_ERROR);
        }
    }

    @Override
    public void removed() {
        loginToken.cancel();
        super.removed();
    }

    private record Label(Component text, int x, int y) {
    }
}
