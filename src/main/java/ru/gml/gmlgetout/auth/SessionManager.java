package ru.gml.gmlgetout.auth;

import com.google.gson.JsonObject;
import ru.gml.gmlgetout.api.GmlApiClient;
import ru.gml.gmlgetout.api.GmlApiException;
import ru.gml.gmlgetout.api.GmlModels;
import ru.gml.gmlgetout.authlib.BridgeTokens;
import ru.gml.gmlgetout.config.GmlBridgeConfig;
import ru.gml.gmlgetout.mixin.BridgeState;
import ru.gml.gmlgetout.pack.LockedContentDigest;
import ru.gml.gmlgetout.pack.ManifestService;
import ru.gml.gmlgetout.pack.ManifestView;
import ru.gml.gmlgetout.util.CancellationToken;
import ru.gml.gmlgetout.util.Executor;
import ru.gml.gmlgetout.util.HashVerifier;
import ru.gml.gmlgetout.util.Json;
import ru.gml.gmlgetout.util.TimeFormat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Owns the game-session lifecycle and runtime heartbeat. The game-session token is held in memory only, unless it was
 * supplied by the official GML launcher via the protected stdin/named channel.
 */
public final class SessionManager implements BridgeTokens {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("gmlgetout/session");

    private final GmlAuthService auth;
    private volatile ManifestService manifests;
    private final MachineIdentity machine;
    private final String channelArgument;
    private final boolean readStdin;
    private final AtomicBoolean finalHeartbeatSent = new AtomicBoolean();

    private volatile ManifestView view;
    private volatile GmlModels.GameSessionResponse gameSession;
    private volatile GmlModels.Posture posture;
    private volatile String runtimePostureDigest = "";
    private volatile String externalGameSessionToken;
    private volatile String launchSessionId;
    private volatile String clientSessionId;
    private volatile String lifecyclePhase = "GameSessionPreparation";
    private volatile ScheduledExecutorService scheduler;
    private final AtomicLong heartbeatSequence = new AtomicLong();

    public SessionManager(GmlAuthService auth, ManifestService manifests, MachineIdentity machine,
                          String channelArgument, boolean readStdin) {
        this.auth = auth;
        this.manifests = manifests;
        this.machine = machine;
        this.channelArgument = channelArgument;
        this.readStdin = readStdin;
        CompletableFuture.supplyAsync(() -> GmlSessionChannel.readFromLaunch(channelArgument, readStdin),
                        Executor.api())
                .thenAccept(token -> token.ifPresent(value -> {
                    externalGameSessionToken = value;
                    LOG.info("Received a game-session token from the launcher session channel. The token is not logged.");
                }));
        Runtime.getRuntime().addShutdownHook(new Thread(this::sendFinalHeartbeat, "gmlgetout-final-heartbeat"));
    }

    private GmlApiClient api() {
        return auth.api();
    }

    public GmlAuthService auth() {
        return auth;
    }

    public ManifestService manifests() {
        return manifests;
    }

    public void rebind(ManifestService manifests) {
        this.manifests = manifests;
    }

    public ManifestView view() {
        return view;
    }

    public void setView(ManifestView value) {
        this.view = value;
    }

    public GmlModels.GameSessionResponse gameSession() {
        return gameSession;
    }

    public GmlModels.Posture posture() {
        return posture;
    }

    public String runtimePostureDigest() {
        return runtimePostureDigest;
    }

    public String launchSessionId() {
        return launchSessionId;
    }

    public String clientSessionId() {
        return clientSessionId;
    }

    public boolean heartbeatRunning() {
        return scheduler != null && !scheduler.isShutdown();
    }

    public String lifecyclePhase() {
        return lifecyclePhase;
    }

    public CompletableFuture<ManifestView> loadView(boolean force, CancellationToken token) {
        return manifests.resolveView(force, token).thenApply(loaded -> {
            view = loaded;
            return loaded;
        });
    }

    public CompletableFuture<GmlModels.GameSessionResponse> ensureGameSession(boolean force, CancellationToken token) {
        return CompletableFuture.supplyAsync(() -> {
            if (!auth.isSignedIn()) {
                throw new GmlApiException(401, "not_signed_in", "Sign in to GML: Get Out! first");
            }
            CancellationToken cancellation = token == null ? CancellationToken.none() : token;
            ManifestView currentView;
            try {
                // A game session must be bound to the currently signed manifest; a stale cache would produce
                // a locked-content digest the backend rejects.
                currentView = manifests.resolveView(true, cancellation).join();
            } catch (CompletionException e) {
                throw propagate(e);
            }
            view = currentView;
            GmlModels.GameSessionResponse existing = gameSession;
            if (!force && existing != null && existing.gameSessionToken != null
                    && !TimeFormat.isExpired(existing.expiresAt, java.time.Duration.ofSeconds(30))) {
                return existing;
            }

            String clientId = java.util.UUID.randomUUID().toString();
            GmlModels.Posture builtPosture = buildPosture(currentView);
            GmlModels.GameSessionRequest request = new GmlModels.GameSessionRequest();
            request.profileName = currentView.slug();
            request.manifestId = currentView.manifestId();
            request.clientSessionId = clientId;
            request.lifecyclePhase = "GameSessionPreparation";
            request.posture = builtPosture;
            String bodyHash = HashVerifier.sha256Hex(Json.toJson(request));
            Proof proof = proof("game-session", "POST", api().endpoints().gameSession().getPath(), bodyHash,
                    cancellation);
            GmlModels.GameSessionResponse response;
            try {
                response = api().postGameSession(api().endpoints().gameSession(), request,
                        GmlModels.GameSessionResponse.class, proof.headers(), cancellation).join();
            } catch (CompletionException e) {
                throw propagate(e);
            }
            if (response == null) {
                throw new GmlApiException(502, "game_session_empty", "The GML backend returned an empty game session");
            }
            if (response.errorCode != null && !response.errorCode.isBlank()) {
                throw new GmlApiException(400, response.errorCode, response.message, response.retryAfterSeconds);
            }
            gameSession = response;
            posture = builtPosture;
            runtimePostureDigest = builtPosture.runtimePostureDigest;
            clientSessionId = clientId;
            launchSessionId = response.launchSessionId != null ? response.launchSessionId : response.sessionId;
            lifecyclePhase = "GameSessionActive";
            finalHeartbeatSent.set(false);
            if (response.gameSessionToken == null || response.gameSessionToken.isBlank()) {
                LOG.warn("GML game session did not include a gameSessionToken; authlib will use the access token");
            }
            startHeartbeat(response);
            return response;
        }, Executor.api());
    }

    private GmlModels.Posture buildPosture(ManifestView view) {
        GmlModels.RuntimePosturePolicy policy = view.posturePolicy();
        String jvmArgsDigest = policy == null ? "" : nullSafe(policy.jvmArgsDigest);
        String classpathDigest = policy == null ? "" : nullSafe(policy.classpathDigest);
        String authlibDigest = policy == null || policy.authlibDigests == null || policy.authlibDigests.isEmpty()
                ? "" : nullSafe(policy.authlibDigests.get(0));
        String locked = LockedContentDigest.compute(view);
        String selfCheck = machine.selfCheckStatus();
        String revision = String.valueOf(GmlBridgeConfig.LAUNCHER_REVISION.get());
        String channel = GmlBridgeConfig.LAUNCHER_CHANNEL.get();
        String rid = GmlBridgeConfig.platform().rid();
        String runtimeDigest = HashVerifier.blake3().hex((
                nullSafe(view.manifestId()) + "\n" + revision + "\n" + channel + "\n" + rid + "\n" + selfCheck + "\n"
                        + jvmArgsDigest + "\n" + classpathDigest + "\n" + authlibDigest + "\n" + locked
        ).getBytes(StandardCharsets.UTF_8));

        GmlModels.Posture built = new GmlModels.Posture();
        built.manifestId = view.manifestId();
        built.launcherRevision = revision;
        built.launcherChannel = channel;
        built.launcherRid = rid;
        built.selfCheckStatus = selfCheck;
        built.jvmArgsDigest = jvmArgsDigest;
        built.classpathDigest = classpathDigest;
        built.authlibDigest = authlibDigest;
        built.lockedContentDigest = locked;
        built.fingerprintClusterId = machine.fingerprintClusterId();
        built.attachHardeningRequired = true;
        built.attachHardeningPresent = machine.attachHardeningPresent(BridgeState.mixinApplied());
        built.undeclaredJavaAgents = machine.javaAgents();
        built.runtimePostureDigest = runtimeDigest;
        return built;
    }

    private Proof proof(String purpose, String method, String path, String bodyHash, CancellationToken token) {
        GmlModels.ProofChallengeRequest challengeRequest = new GmlModels.ProofChallengeRequest();
        challengeRequest.purpose = purpose;
        challengeRequest.method = method;
        challengeRequest.path = path;
        challengeRequest.bodySha256Hex = bodyHash;
        challengeRequest.machineClientKind = GmlBridgeConfig.MACHINE_CLIENT_KIND.get();
        challengeRequest.protocolVersion = GmlBridgeConfig.PROTOCOL_VERSION.get();
        GmlModels.ProofChallengeResponse challenge;
        try {
            challenge = api().post(api().endpoints().proofChallenge(), challengeRequest,
                    GmlModels.ProofChallengeResponse.class, true, token).join();
        } catch (CompletionException e) {
            throw propagate(e);
        }
        if (challenge == null || challenge.challengeId == null || challenge.challengeId.isBlank()
                || challenge.errorCode != null) {
            throw new GmlApiException(502, "proof_challenge_failed", challenge == null
                    ? "The GML backend returned an empty proof challenge" : challenge.message);
        }
        String challengeMethod = challenge.method == null ? method : challenge.method;
        String challengePath = challenge.path == null ? path : challenge.path;
        String challengeHash = challenge.bodySha256Hex == null ? bodyHash : challenge.bodySha256Hex;
        String canonical = ProofKeys.canonical(challenge.challengeId, challenge.purpose == null ? purpose
                : challenge.purpose, challengeMethod, challengePath, challengeHash, challenge.sessionId);
        String signature = ProofKeys.signBase64Url(auth.proofSeed(), canonical);
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("X-GML-Machine-Proof-Challenge-Id", challenge.challengeId);
        headers.put("X-GML-Machine-Proof-Signature", signature);
        TokenStore.StoredSession session = auth.current();
        if (session != null && session.trustedDeviceId != null && !session.trustedDeviceId.isBlank()) {
            headers.put("X-GML-Machine-Trusted-Device-Id", session.trustedDeviceId);
        }
        return new Proof(headers);
    }

    private record Proof(Map<String, String> headers) {
    }

    private void startHeartbeat(GmlModels.GameSessionResponse response) {
        stopHeartbeat();
        if (!GmlBridgeConfig.HEARTBEAT_ENABLED.get() || response == null) {
            return;
        }
        ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(
                new Executor.NamedFactory("gmlgetout-heartbeat-", true));
        scheduler = executor;
        int min = positive(response.firstHeartbeatMinSeconds, 15);
        int max = Math.max(min, positive(response.firstHeartbeatMaxSeconds, 45));
        long delay = ThreadLocalRandom.current().nextLong(min, max + 1L);
        executor.schedule(() -> heartbeatOnce(executor, min, max), delay, TimeUnit.SECONDS);
    }

    private void heartbeatOnce(ScheduledExecutorService executor, int fallbackMin, int fallbackMax) {
        if (executor.isShutdown()) {
            return;
        }
        try {
            if (!auth.isSignedIn() || gameSession == null) {
                stopHeartbeat();
                return;
            }
            if (auth.shouldRefresh()) {
                auth.refresh().join();
            }
            GmlModels.HeartbeatRequest request = heartbeatRequest("GameSessionActive", "running", true);
            String bodyHash = HashVerifier.sha256Hex(Json.toJson(request));
            Proof proof = proof("runtime-heartbeat", "POST", api().endpoints().runtimeHeartbeat().getPath(), bodyHash,
                    CancellationToken.none());
            Map<String, String> headers = new LinkedHashMap<>(proof.headers());
            if (launchSessionId != null && !launchSessionId.isBlank()) {
                headers.put("X-GML-Launch-Session-Id", launchSessionId);
            }
            api().post(api().endpoints().runtimeHeartbeat(), request, JsonObject.class, true, headers,
                    CancellationToken.none()).join();
            lifecyclePhase = "GameSessionActive";
            GmlModels.GameSessionResponse response = gameSession;
            int min = positive(response == null ? null : response.heartbeatMinSeconds, 180);
            int max = Math.max(min, positive(response == null ? null : response.heartbeatMaxSeconds, 780));
            long delay = ThreadLocalRandom.current().nextLong(min, max + 1L);
            if (!executor.isShutdown()) {
                executor.schedule(() -> heartbeatOnce(executor, min, max), delay, TimeUnit.SECONDS);
            }
        } catch (Exception e) {
            LOG.debug("Runtime heartbeat failed: {}", e.getClass().getSimpleName());
            if (!executor.isShutdown()) {
                int min = positive(gameSession == null ? null : gameSession.heartbeatMinSeconds, 180);
                int max = Math.max(min, positive(gameSession == null ? null : gameSession.heartbeatMaxSeconds, 780));
                long delay = Math.min(60, Math.max(fallbackMin, min));
                executor.schedule(() -> heartbeatOnce(executor, fallbackMin, fallbackMax), delay, TimeUnit.SECONDS);
            }
        }
    }

    private GmlModels.HeartbeatRequest heartbeatRequest(String phase, String monitorStatus, boolean alive) {
        GmlModels.HeartbeatRequest request = new GmlModels.HeartbeatRequest();
        request.launchSessionId = launchSessionId;
        request.sequence = heartbeatSequence.incrementAndGet();
        request.observedAt = TimeFormat.nowIso();
        request.launcherRevision = String.valueOf(GmlBridgeConfig.LAUNCHER_REVISION.get());
        request.launcherChannel = GmlBridgeConfig.LAUNCHER_CHANNEL.get();
        request.launcherRid = GmlBridgeConfig.platform().rid();
        request.selfCheckStatus = machine.selfCheckStatus();
        request.lifecyclePhase = phase;
        request.monitorStatus = monitorStatus;
        request.jvmAlive = alive;
        request.runtimePostureDigest = runtimePostureDigest;
        request.detailsCode = "";
        return request;
    }

    /** Best-effort final heartbeat, invoked from the shutdown hook and the game-shutdown event. */
    public void sendFinalHeartbeat() {
        if (!finalHeartbeatSent.compareAndSet(false, true)) {
            return;
        }
        stopHeartbeat();
        try {
            if (!auth.isSignedIn() || gameSession == null || launchSessionId == null) {
                return;
            }
            lifecyclePhase = "ExitCleanup";
            GmlModels.HeartbeatRequest request = heartbeatRequest("ExitCleanup", "exited", false);
            String bodyHash = HashVerifier.sha256Hex(Json.toJson(request));
            Proof proof = proof("runtime-heartbeat", "POST", api().endpoints().runtimeHeartbeat().getPath(), bodyHash,
                    CancellationToken.none());
            Map<String, String> headers = new LinkedHashMap<>(proof.headers());
            headers.put("X-GML-Launch-Session-Id", launchSessionId);
            api().post(api().endpoints().runtimeHeartbeat(), request, JsonObject.class, true, headers,
                    CancellationToken.none()).get(8, TimeUnit.SECONDS);
        } catch (Exception e) {
            LOG.debug("Final runtime heartbeat was not delivered: {}", e.getClass().getSimpleName());
        }
    }

    public void onLogout() {
        stopHeartbeat();
        gameSession = null;
        posture = null;
        runtimePostureDigest = "";
        launchSessionId = null;
        clientSessionId = null;
        externalGameSessionToken = null;
        finalHeartbeatSent.set(false);
    }

    public void stopHeartbeat() {
        ScheduledExecutorService current = scheduler;
        scheduler = null;
        if (current != null) {
            current.shutdownNow();
        }
    }

    private static int positive(Integer value, int fallback) {
        return value == null || value <= 0 ? fallback : value;
    }

    private static String nullSafe(String value) {
        return value == null ? "" : value;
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

    // ------------------------------------------------------------------ BridgeTokens

    @Override
    public String gameSessionToken() {
        String external = externalGameSessionToken;
        if (external != null && !external.isBlank()) {
            return external;
        }
        GmlModels.GameSessionResponse current = gameSession;
        if (current == null || current.gameSessionToken == null || current.gameSessionToken.isBlank()) {
            return null;
        }
        if (TimeFormat.isExpired(current.expiresAt, java.time.Duration.ofSeconds(30))) {
            return null;
        }
        return current.gameSessionToken;
    }

    @Override
    public String accessToken() {
        return auth.accessToken();
    }

    @Override
    public String hwid() {
        return machine.hwid();
    }

    @Override
    public boolean signedIn() {
        return auth.isSignedIn();
    }

    @Override
    public boolean refresh() {
        try {
            return auth.refresh().join();
        } catch (RuntimeException e) {
            return false;
        }
    }

    @Override
    public boolean ensureGameSession() {
        if (gameSessionToken() != null && !gameSessionToken().isBlank()) {
            return true;
        }
        try {
            ensureGameSession(false, CancellationToken.none()).get(25, TimeUnit.SECONDS);
            return true;
        } catch (Exception e) {
            LOG.warn("Could not create a GML game session before join: {}", e.getClass().getSimpleName());
            return false;
        }
    }

    @Override
    public PlayerInfo player() {
        TokenStore.StoredSession session = auth.current();
        if (session == null) {
            return null;
        }
        String uuid = session.userUuid;
        String name = session.login;
        if (uuid == null || uuid.isBlank() || name == null || name.isBlank()) {
            return null;
        }
        try {
            return new PlayerInfo(java.util.UUID.fromString(uuid), name);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    @Override
    public String profileSlug() {
        ManifestView current = view;
        if (current != null) {
            return current.slug();
        }
        String configured = GmlBridgeConfig.GAME_SESSION_PROFILE.get();
        return configured == null ? "" : configured;
    }

    public String externalGameSessionTokenPresent() {
        return externalGameSessionToken != null ? "yes" : "no";
    }

    public Map<String, String> safeStatus() {
        ManifestView current = view;
        Map<String, String> status = new LinkedHashMap<>();
        status.put("signedIn", String.valueOf(auth.isSignedIn()));
        status.put("profile", current == null ? "" : current.slug());
        status.put("manifestId", current == null ? "" : nullSafe(current.manifestId()));
        status.put("gameSession", gameSession != null ? "active" : "none");
        status.put("heartbeat", heartbeatRunning() ? "running" : "stopped");
        status.put("externalSessionToken", externalGameSessionTokenPresent());
        status.put("runtimePostureDigest", runtimePostureDigest);
        return status;
    }

    public String summaryLine() {
        if (!auth.isSignedIn()) {
            return "Not signed in";
        }
        if (gameSession == null) {
            return "Signed in; no game session";
        }
        return "Game session active; heartbeat " + (heartbeatRunning() ? "running" : "stopped");
    }
}
