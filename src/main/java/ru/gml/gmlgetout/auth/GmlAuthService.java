package ru.gml.gmlgetout.auth;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import ru.gml.gmlgetout.api.GmlApiClient;
import ru.gml.gmlgetout.api.GmlApiException;
import ru.gml.gmlgetout.api.GmlEndpoints;
import ru.gml.gmlgetout.api.GmlModels;
import ru.gml.gmlgetout.config.GmlBridgeConfig;
import ru.gml.gmlgetout.packet.PacketRules;
import ru.gml.gmlgetout.util.CancellationToken;
import ru.gml.gmlgetout.util.Executor;
import ru.gml.gmlgetout.util.HashVerifier;
import ru.gml.gmlgetout.util.Json;
import ru.gml.gmlgetout.util.Platform;
import ru.gml.gmlgetout.util.TimeFormat;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicReference;

/**
 * GML v1 authentication: password/TOTP, token-only, session restore and machine-proof refresh. Every operation is
 * asynchronous and token material is kept only in TokenStore / memory.
 */
public final class GmlAuthService {
    public record LoginResult(TokenStore.StoredSession session, GmlModels.LoginResponse response) {
    }

    private volatile GmlApiClient api;
    private final TokenStore store;
    private final MachineIdentity machine;
    private final Object refreshLock = new Object();
    private final AtomicReference<CompletableFuture<Boolean>> refreshInFlight = new AtomicReference<>();
    private volatile TokenStore.StoredSession session;

    public GmlAuthService(GmlApiClient api, TokenStore store, MachineIdentity machine) {
        this.api = api;
        this.store = store;
        this.machine = machine;
        this.session = store.load();
    }

    public GmlApiClient api() {
        return api;
    }

    public void rebind(GmlApiClient api) {
        this.api = api;
    }

    public TokenStore.StoredSession current() {
        TokenStore.StoredSession value = session;
        return value == null ? null : value.copy();
    }

    public boolean isSignedIn() {
        TokenStore.StoredSession value = session;
        return value != null && value.hasAccessToken();
    }

    public String accessToken() {
        TokenStore.StoredSession value = session;
        return value == null ? null : value.accessToken;
    }

    public String refreshCredential() {
        TokenStore.StoredSession value = session;
        return value == null ? null : value.refreshCredential;
    }

    public String proofSeed() {
        TokenStore.StoredSession value = session;
        return value == null ? null : value.proofSeedBase64Url;
    }

    public String sessionId() {
        TokenStore.StoredSession value = session;
        return value == null ? null : value.sessionId;
    }

    public String hwid() {
        return machine.hwid();
    }

    public MachineIdentity machine() {
        return machine;
    }

    public TokenStore tokenStore() {
        return store;
    }

    public CompletableFuture<LoginResult> login(String login, String password, String totp, boolean rememberDevice,
                                                CancellationToken token) {
        return CompletableFuture.supplyAsync(() -> {
            token.throwIfCancelled();
            ProofKeys.ProofKey proofKey = ProofKeys.generate();
            GmlModels.LoginRequest request = new GmlModels.LoginRequest();
            request.login = login == null ? "" : login.trim();
            request.password = password;
            String code = totp == null ? null : totp.trim();
            String totpField = GmlBridgeConfig.TOTP_FIELD.get();
            if (code != null && !code.isEmpty()) {
                if (totpField.equalsIgnoreCase("twoFactorCode") || totpField.equalsIgnoreCase("both")) {
                    request.twoFactorCode = code;
                }
                if (totpField.equalsIgnoreCase("totp") || totpField.equalsIgnoreCase("both")) {
                    request.totp = code;
                }
            }
            request.accessToken = "";
            request.proofPublicKey = proofKey.publicKeyBase64Url();
            request.proofKeyAlgorithm = "ED25519";
            request.machineClientKind = GmlBridgeConfig.MACHINE_CLIENT_KIND.get();
            request.protocolVersion = GmlBridgeConfig.PROTOCOL_VERSION.get();
            request.rememberDeviceRequested = rememberDevice;
            request.secureStorageAvailable = GmlBridgeConfig.SECURE_STORAGE_AVAILABLE.get();
            request.deviceLabel = GmlBridgeConfig.DEVICE_LABEL.get();
            request.platform = GmlBridgeConfig.platform().platformId();
            request.launcherVersion = GmlBridgeConfig.LAUNCHER_VERSION.get();

            GmlModels.LoginResponse response;
            try {
                response = postLogin(request, loginVariables(request, proofKey), token);
            } catch (CompletionException e) {
                throw propagate(e);
            }
            checkLoginResponse(response);
            TokenStore.StoredSession stored = fromLogin(response, proofKey);
            save(stored);
            return new LoginResult(stored.copy(), response);
        }, Executor.api());
    }

    public CompletableFuture<LoginResult> tokenOnly(String accessToken, CancellationToken token) {
        return CompletableFuture.supplyAsync(() -> {
            if (accessToken == null || accessToken.isBlank()) {
                throw new GmlApiException(400, "access_token_required", "Paste an access token or use password sign-in.");
            }
            token.throwIfCancelled();
            ProofKeys.ProofKey proofKey = ProofKeys.generate();
            GmlModels.LoginRequest request = new GmlModels.LoginRequest();
            request.login = "";
            request.password = null;
            request.totp = null;
            request.twoFactorCode = null;
            request.accessToken = accessToken.trim();
            request.proofPublicKey = proofKey.publicKeyBase64Url();
            request.proofKeyAlgorithm = "ED25519";
            request.machineClientKind = GmlBridgeConfig.MACHINE_CLIENT_KIND.get();
            request.protocolVersion = GmlBridgeConfig.PROTOCOL_VERSION.get();
            request.rememberDeviceRequested = GmlBridgeConfig.REMEMBER_DEVICE_REQUESTED.get();
            request.secureStorageAvailable = GmlBridgeConfig.SECURE_STORAGE_AVAILABLE.get();
            request.deviceLabel = GmlBridgeConfig.DEVICE_LABEL.get();
            request.platform = GmlBridgeConfig.platform().platformId();
            request.launcherVersion = GmlBridgeConfig.LAUNCHER_VERSION.get();
            GmlModels.LoginResponse response;
            try {
                response = postLogin(request, loginVariables(request, proofKey), token);
            } catch (CompletionException e) {
                throw propagate(e);
            }
            checkLoginResponse(response);
            TokenStore.StoredSession stored = fromLogin(response, proofKey);
            if (stored.accessToken == null || stored.accessToken.isBlank()) {
                stored.accessToken = accessToken.trim();
            }
            save(stored);
            return new LoginResult(stored.copy(), response);
        }, Executor.api());
    }

    /**
     * Sends the login request through the optional packet preset. The preset can replace the whole body, merge extra
     * fields, add headers/query parameters and compute an HMAC X-Client-Signature header. The response can be mapped
     * from a non-standard JSON shape before it is parsed into the GML model.
     */
    private GmlModels.LoginResponse postLogin(GmlModels.LoginRequest request, java.util.Map<String, String> variables,
                                              CancellationToken token) {
        var rules = api.packetRules();
        JsonObject nativeBody = JsonParser.parseString(Json.toJson(request)).getAsJsonObject();
        JsonObject body = rules.loginBody(nativeBody, variables);
        JsonObject raw = api.post(api.endpoints().login(), body, JsonObject.class, false, token).join();
        JsonObject mapped = rules.mapLoginResponse(raw);
        return mapped == null ? null : Json.fromJson(mapped.toString(), GmlModels.LoginResponse.class);
    }

    private java.util.Map<String, String> loginVariables(GmlModels.LoginRequest request, ProofKeys.ProofKey proofKey) {
        java.util.Map<String, String> vars = new java.util.LinkedHashMap<>();
        vars.put("login", request.login == null ? "" : request.login);
        vars.put("password", request.password == null ? "" : request.password);
        vars.put("totp", request.totp == null ? "" : request.totp);
        vars.put("twoFactorCode", request.twoFactorCode == null ? "" : request.twoFactorCode);
        vars.put("accessToken", request.accessToken == null ? "" : request.accessToken);
        vars.put("proofPublicKey", proofKey.publicKeyBase64Url());
        vars.put("proofKeyAlgorithm", "ED25519");
        vars.put("machineClientKind", request.machineClientKind == null ? "" : request.machineClientKind);
        vars.put("protocolVersion", String.valueOf(request.protocolVersion));
        vars.put("rememberDeviceRequested", String.valueOf(request.rememberDeviceRequested));
        vars.put("secureStorageAvailable", String.valueOf(request.secureStorageAvailable));
        vars.put("deviceLabel", request.deviceLabel == null ? "" : request.deviceLabel);
        vars.put("platform", request.platform == null ? "" : request.platform);
        vars.put("launcherVersion", request.launcherVersion == null ? "" : request.launcherVersion);
        vars.put("hwid", machine.hwid());
        return java.util.Map.copyOf(vars);
    }

    public CompletableFuture<Boolean> restoreSession(CancellationToken token) {
        return CompletableFuture.supplyAsync(() -> {
            TokenStore.StoredSession current = session;
            if (current == null) {
                current = store.load();
                session = current;
            }
            if (current == null || !current.hasAccessToken()) {
                return false;
            }
            token.throwIfCancelled();
            try {
                GmlModels.SessionResponse response = fetchSession(current, token);
                if (response != null && response.errorCode != null) {
                    throw new GmlApiException(401, response.errorCode, response.message, response.retryAfterSeconds,
                            null, null);
                }
                applySessionResponse(current, response);
                save(current);
                return true;
            } catch (CompletionException | GmlApiException e) {
                Throwable cause = e instanceof CompletionException && e.getCause() != null ? e.getCause() : e;
                if (cause instanceof GmlApiException apiError
                        && (apiError.unauthorized() || apiError.statusCode() == 404)) {
                    if (current.hasRefresh() && refreshOnce().join()) {
                        return true;
                    }
                    clearLocal();
                    return false;
                }
                if (current.hasAccessToken() && !current.accessExpired()) {
                    // A transient network error should not destroy a valid saved session.
                    return true;
                }
                throw propagate(e);
            }
        }, Executor.api());
    }

    public CompletableFuture<Boolean> refresh() {
        synchronized (refreshLock) {
            CompletableFuture<Boolean> existing = refreshInFlight.get();
            if (existing != null) {
                return existing;
            }
            CompletableFuture<Boolean> future = refreshOnce();
            refreshInFlight.set(future);
            future.whenComplete((ok, error) -> {
                synchronized (refreshLock) {
                    refreshInFlight.compareAndSet(future, null);
                }
            });
            return future;
        }
    }

    private CompletableFuture<Boolean> refreshOnce() {
        return CompletableFuture.supplyAsync(() -> {
            synchronized (refreshLock) {
                TokenStore.StoredSession current = session;
                if (current == null || !current.hasRefresh() || current.proofSeedBase64Url == null) {
                    return false;
                }
                try {
                    GmlModels.RefreshVerifyRequest verifyRequest = new GmlModels.RefreshVerifyRequest();
                    verifyRequest.refreshCredential = current.refreshCredential;
                    verifyRequest.trustedDeviceId = current.trustedDeviceId;
                    String verifyJson = Json.toJson(verifyRequest);
                    String verifyHash = HashVerifier.sha256Hex(verifyJson);

                    GmlModels.RefreshChallengeRequest challengeRequest = new GmlModels.RefreshChallengeRequest();
                    challengeRequest.refreshCredential = current.refreshCredential;
                    challengeRequest.trustedDeviceId = current.trustedDeviceId;
                    challengeRequest.machineClientKind = GmlBridgeConfig.MACHINE_CLIENT_KIND.get();
                    challengeRequest.protocolVersion = GmlBridgeConfig.PROTOCOL_VERSION.get();
                    challengeRequest.verifyBodySha256Hex = verifyHash;

                    GmlModels.RefreshChallengeResponse challenge = api.post(api.endpoints().refreshChallenge(),
                            challengeRequest, GmlModels.RefreshChallengeResponse.class, false,
                            CancellationToken.none()).join();
                    if (challenge == null || challenge.errorCode != null) {
                        return false;
                    }
                    if (challenge.challengeId == null || challenge.challengeId.isBlank()) {
                        return false;
                    }
                    String method = challenge.method == null ? "POST" : challenge.method;
                    String path = challenge.path == null ? api.endpoints().refreshVerify().getPath() : challenge.path;
                    String bodyHash = challenge.bodySha256Hex == null ? verifyHash : challenge.bodySha256Hex;
                    String canonical = ProofKeys.canonical(challenge.challengeId, challenge.purpose == null
                            ? "refresh" : challenge.purpose, method, path, bodyHash, challenge.sessionId);
                    String signature = ProofKeys.signBase64Url(current.proofSeedBase64Url, canonical);

                    java.util.Map<String, String> headers = new java.util.LinkedHashMap<>();
                    headers.put("X-GML-Machine-Proof-Challenge-Id", challenge.challengeId);
                    headers.put("X-GML-Machine-Proof-Signature", signature);
                    if (current.trustedDeviceId != null && !current.trustedDeviceId.isBlank()) {
                        headers.put("X-GML-Machine-Trusted-Device-Id", current.trustedDeviceId);
                    }
                    GmlModels.RefreshVerifyResponse verify = api.post(api.endpoints().refreshVerify(),
                            verifyRequest, GmlModels.RefreshVerifyResponse.class, false, headers,
                            CancellationToken.none()).join();
                    if (verify == null || verify.errorCode != null || verify.accessToken == null
                            || verify.accessToken.isBlank()) {
                        return false;
                    }
                    current.accessToken = verify.accessToken;
                    current.tokenType = verify.tokenType == null ? "Bearer" : verify.tokenType;
                    current.accessExpiresAt = verify.expiresAt;
                    if (verify.refreshCredential != null && !verify.refreshCredential.isBlank()) {
                        current.refreshCredential = verify.refreshCredential;
                    }
                    if (verify.refreshExpiresAt != null) {
                        current.refreshExpiresAt = verify.refreshExpiresAt;
                    }
                    if (verify.sessionId != null) {
                        current.sessionId = verify.sessionId;
                    }
                    if (verify.player != null) {
                        current.gmlPlayerId = verify.player.gmlPlayerId;
                        current.websiteUserId = verify.player.websiteUserId;
                        current.userUuid = verify.player.userUuid;
                        current.login = verify.player.login;
                    }
                    if (verify.gmlCapabilities != null) {
                        current.capabilities = new ArrayList<>(verify.gmlCapabilities);
                    }
                    current.savedAt = TimeFormat.nowIso();
                    save(current);
                    return true;
                } catch (RuntimeException e) {
                    return false;
                }
            }
        }, Executor.api());
    }

    public CompletableFuture<Void> logout() {
        TokenStore.StoredSession current = session;
        if (current == null) {
            return CompletableFuture.completedFuture(null);
        }
        GmlModels.LogoutRequest request = new GmlModels.LogoutRequest();
        request.refreshCredential = current.refreshCredential;
        request.sessionId = current.sessionId;
        request.reason = "client_sign_out";
        CancellationToken token = CancellationToken.none();
        CompletableFuture<Void> remote = current.hasAccessToken()
                ? api.post(api.endpoints().logout(), request, Void.class, true, token)
                    .handle((ignored, error) -> null)
                : CompletableFuture.completedFuture(null);
        return remote.thenRun(this::clearLocal);
    }

    public void clearLocal() {
        session = null;
        store.clear();
    }

    public CompletableFuture<Boolean> checkSession() {
        return CompletableFuture.supplyAsync(() -> {
            try {
                TokenStore.StoredSession current = session;
                GmlModels.SessionResponse response = fetchSession(current, CancellationToken.none());
                if (current != null) {
                    applySessionResponse(current, response);
                    save(current);
                }
                return response != null && response.errorCode == null;
            } catch (RuntimeException e) {
                return false;
            }
        }, Executor.api());
    }

    /**
     * Reads the current session. GML deployments normally use GET; a preset can replace this with a POST/body/response
     * mapping (for example Vestalis checkToken) via packets.json's session section.
     */
    private GmlModels.SessionResponse fetchSession(TokenStore.StoredSession current, CancellationToken token) {
        PacketRules rules = api.packetRules();
        URI sessionUri = api.endpoints().session();
        if (current != null && rules.session().enabled()) {
            Map<String, String> vars = new LinkedHashMap<>();
            vars.put("accessToken", current.accessToken == null ? "" : current.accessToken);
            vars.put("refreshCredential", current.refreshCredential == null ? "" : current.refreshCredential);
            vars.put("sessionId", current.sessionId == null ? "" : current.sessionId);
            vars.put("hwid", hwid());
            JsonObject body = rules.sessionBody(vars);
            String method = rules.session().method() == null || rules.session().method().isBlank()
                    ? "GET" : rules.session().method();
            JsonObject raw = api.exchange(method, sessionUri, body, JsonObject.class, true, token).join();
            JsonObject mapped = rules.mapSessionResponse(raw);
            return mapped == null ? null : Json.fromJson(mapped.toString(), GmlModels.SessionResponse.class);
        }
        return api.get(sessionUri, GmlModels.SessionResponse.class, true, token).join();
    }

    public boolean shouldRefresh() {
        TokenStore.StoredSession current = session;
        if (current == null || !current.hasRefresh() || current.accessExpiresAt == null) {
            return false;
        }
        int threshold = Math.max(0, GmlBridgeConfig.ACCESS_TOKEN_REFRESH_THRESHOLD_MINUTES.get());
        return TimeFormat.isExpired(current.accessExpiresAt, java.time.Duration.ofMinutes(threshold));
    }

    private TokenStore.StoredSession fromLogin(GmlModels.LoginResponse response, ProofKeys.ProofKey proofKey) {
        TokenStore.StoredSession stored = new TokenStore.StoredSession();
        stored.baseUrl = GmlBridgeConfig.baseUrl();
        stored.accessToken = response.accessToken;
        stored.tokenType = response.tokenType == null ? "Bearer" : response.tokenType;
        stored.accessExpiresAt = response.expiresAt;
        stored.refreshCredential = response.refreshCredential;
        stored.refreshExpiresAt = response.refreshExpiresAt;
        stored.sessionId = response.sessionId;
        if (response.player != null) {
            stored.gmlPlayerId = response.player.gmlPlayerId;
            stored.websiteUserId = response.player.websiteUserId;
            stored.userUuid = response.player.userUuid;
            stored.login = response.player.login;
        }
        stored.proofSeedBase64Url = proofKey.seedBase64Url();
        stored.proofPublicKeyBase64Url = proofKey.publicKeyBase64Url();
        stored.trustedDeviceId = trustedDeviceId(response.trustedDevice);
        stored.hwid = machine.hwid();
        stored.capabilities = response.gmlCapabilities == null ? new ArrayList<>() : new ArrayList<>(response.gmlCapabilities);
        return stored;
    }

    private void applySessionResponse(TokenStore.StoredSession stored, GmlModels.SessionResponse response) {
        if (response == null) {
            return;
        }
        stored.gmlPlayerId = response.gmlPlayerId;
        stored.websiteUserId = response.websiteUserId;
        stored.userUuid = response.userUuid;
        stored.login = response.login;
        if (response.accessToken != null && !response.accessToken.isBlank()) {
            stored.accessToken = response.accessToken;
            if (response.tokenType != null && !response.tokenType.isBlank()) {
                stored.tokenType = response.tokenType;
            }
        }
        if (response.expiresAt != null) {
            stored.accessExpiresAt = response.expiresAt;
        }
        if (response.sessionId != null) {
            stored.sessionId = response.sessionId;
        }
        String trusted = trustedDeviceId(response.trustedDevice);
        if (trusted != null) {
            stored.trustedDeviceId = trusted;
        }
        if (response.gmlCapabilities != null) {
            stored.capabilities = new ArrayList<>(response.gmlCapabilities);
        }
    }

    private void save(TokenStore.StoredSession stored) {
        session = stored.copy();
        store.save(stored);
    }

    private static String trustedDeviceId(JsonElement element) {
        if (element == null || element.isJsonNull()) {
            return null;
        }
        if (element.isJsonPrimitive()) {
            return element.getAsString();
        }
        if (element.isJsonObject()) {
            JsonObject object = element.getAsJsonObject();
            for (String key : List.of("trustedDeviceId", "id", "deviceId")) {
                JsonElement value = object.get(key);
                if (value != null && value.isJsonPrimitive() && !value.getAsString().isBlank()) {
                    return value.getAsString();
                }
            }
        }
        return null;
    }

    private static void checkLoginResponse(GmlModels.LoginResponse response) {
        if (response == null) {
            throw new GmlApiException(500, "empty_response", "The GML backend returned an empty response");
        }
        if (response.errorCode != null && !response.errorCode.isBlank()) {
            throw new GmlApiException(400, response.errorCode, response.message, response.retryAfterSeconds,
                    null, null);
        }
        if (response.accessToken == null || response.accessToken.isBlank()) {
            throw new GmlApiException(400, "access_token_missing", "The GML backend did not return an access token");
        }
    }

    private static RuntimeException propagate(Throwable throwable) {
        Throwable current = throwable;
        while ((current instanceof CompletionException || current instanceof java.util.concurrent.ExecutionException)
                && current.getCause() != null) {
            current = current.getCause();
        }
        if (current instanceof RuntimeException runtime) {
            return runtime;
        }
        return new GmlApiException(500, "request_failed", current.getMessage() == null ? "Request failed" : current.getMessage());
    }

    public static GmlEndpoints endpoints() {
        return GmlEndpoints.fromConfig();
    }

    public String platformId() {
        return Platform.parse(GmlBridgeConfig.platformConfig()).platformId();
    }

    public Map<String, String> safeSummary() {
        TokenStore.StoredSession current = session;
        if (current == null) {
            return Map.of("signedIn", "false");
        }
        return Map.of(
                "signedIn", "true",
                "login", current.login == null ? "" : current.login,
                "expiresAt", current.accessExpiresAt == null ? "" : current.accessExpiresAt,
                "hasRefresh", String.valueOf(current.hasRefresh())
        );
    }
}
