package ru.gml.gmlbridge;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ru.gml.gmlbridge.api.GmlApiClient;
import ru.gml.gmlbridge.api.GmlEndpoints;
import ru.gml.gmlbridge.api.RequestLog;
import ru.gml.gmlbridge.auth.GmlAuthService;
import ru.gml.gmlbridge.auth.MachineIdentity;
import ru.gml.gmlbridge.auth.SessionManager;
import ru.gml.gmlbridge.auth.TokenStore;
import ru.gml.gmlbridge.authlib.AuthlibBridgeServer;
import ru.gml.gmlbridge.authlib.LocalYggdrasil;
import ru.gml.gmlbridge.authlib.SkinService;
import ru.gml.gmlbridge.authlib.TextureSigner;
import ru.gml.gmlbridge.authlib.YggdrasilProxy;
import ru.gml.gmlbridge.config.GmlBridgeConfig;
import ru.gml.gmlbridge.mixin.BridgeBootstrap;
import ru.gml.gmlbridge.mixin.EarlyConfig;
import ru.gml.gmlbridge.pack.GameInstaller;
import ru.gml.gmlbridge.pack.JavaRuntimeService;
import ru.gml.gmlbridge.pack.LocalPackScanner;
import ru.gml.gmlbridge.pack.ManifestService;
import ru.gml.gmlbridge.pack.ModCatalogService;
import ru.gml.gmlbridge.pack.OptionalSelectionStore;
import ru.gml.gmlbridge.pack.PackDownloadService;
import ru.gml.gmlbridge.util.CancellationToken;
import ru.gml.gmlbridge.util.Executor;
import ru.gml.gmlbridge.util.Http;
import ru.gml.gmlbridge.util.Platform;

import java.nio.file.Path;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Client-only service graph. Initialized once after NeoForge config loading. */
public final class GmlBridge {
    private static final Logger LOG = LoggerFactory.getLogger("gmlbridge");
    private static volatile GmlBridge instance;

    private final RequestLog requestLog = new RequestLog();
    private volatile boolean initialized;
    private volatile String lastError = "";
    private volatile boolean restartRequired;
    private volatile boolean authlibWasEarly;
    private volatile String previousAuthlibBind = "";
    private volatile String previousBaseUrl = "";

    private volatile Http http;
    private volatile GmlEndpoints endpoints;
    private volatile GmlApiClient api;
    private volatile TokenStore tokenStore;
    private volatile MachineIdentity machine;
    private volatile GmlAuthService auth;
    private volatile ManifestService manifests;
    private volatile ModCatalogService catalog;
    private volatile LocalPackScanner scanner;
    private volatile PackDownloadService downloads;
    private volatile OptionalSelectionStore selections;
    private volatile SessionManager session;
    private volatile GameInstaller installer;
    private volatile JavaRuntimeService runtimes;
    private volatile SkinService skins;
    private volatile AuthlibBridgeServer bridge;
    private volatile YggdrasilProxy proxy;
    private volatile LocalYggdrasil localYggdrasil;
    private volatile ScheduledExecutorService refreshScheduler;

    private GmlBridge() {
    }

    public static GmlBridge get() {
        GmlBridge current = instance;
        if (current == null) {
            synchronized (GmlBridge.class) {
                current = instance;
                if (current == null) {
                    current = new GmlBridge();
                    instance = current;
                }
            }
        }
        return current;
    }

    public synchronized void initialize() {        if (initialized) {
            return;
        }
        try {
            GmlBridgeConfig.writeBootstrap();
            buildCore();
            requestLog.setEnabled(GmlBridgeConfig.REQUEST_LOG_ENABLED.get());
            initialized = true;
            startRefreshScheduler();
            if (GmlBridgeConfig.AUTO_LOGIN_ON_START.get()) {
                auth.restoreSession(CancellationToken.none()).thenAccept(ok -> {
                    if (ok && GmlBridgeConfig.AUTO_CREATE_GAME_SESSION.get()) {
                        session.ensureGameSession(false, CancellationToken.none()).exceptionally(error -> {
                            LOG.debug("Automatic game session was not created: {}", error.getClass().getSimpleName());
                            return null;
                        });
                    }
                });
            }
            LOG.info("GML Bridge initialized (baseUrl={}, authlib={})", endpoints.baseUrl(),
                    bridge == null ? "disabled" : bridgeUrl());
        } catch (Throwable e) {
            lastError = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            LOG.error("Unable to initialize GML Bridge", e);
        }
    }

    private void buildCore() {
        http = new Http(httpSettings());
        endpoints = GmlEndpoints.fromConfig();
        previousBaseUrl = endpoints.baseUrl();
        api = newApi(endpoints, http);
        tokenStore = new TokenStore(TokenStore.parseMode(GmlBridgeConfig.tokenStorage()), GmlBridgeConfig.tokenFile());
        machine = new MachineIdentity(GmlBridgeConfig.configDir());
        auth = new GmlAuthService(api, tokenStore, machine);
        api.setRefreshHandler(this::refreshForApi);
        manifests = new ManifestService(api, GmlBridgeConfig.cacheDir(), GmlBridgeConfig.CACHE_ENABLED.get(),
                GmlBridgeConfig.CACHE_MAX_AGE_MINUTES.get());
        scanner = new LocalPackScanner();
        catalog = new ModCatalogService(api, GmlBridgeConfig.cacheDir().resolve("icons"),
                GmlBridgeConfig.CACHE_MAX_AGE_MINUTES.get());
        downloads = new PackDownloadService(api, scanner);
        installer = new GameInstaller(api);
        runtimes = new JavaRuntimeService(api, manifests, GmlBridgeConfig.configDir().resolve("runtime"));
        selections = new OptionalSelectionStore(GmlBridgeConfig.gameDir());
        session = new SessionManager(auth, manifests, machine, GmlBridgeConfig.GAME_SESSION_CHANNEL_ARG.get(),
                GmlBridgeConfig.READ_GAME_SESSION_TOKEN_FROM_STDIN.get());
        api.setRefreshHandler(this::refreshForApi);
        rebuildAuthlib();
    }

    private java.util.concurrent.CompletableFuture<Boolean> refreshForApi() {
        GmlAuthService current = auth;
        if (current == null) {
            return java.util.concurrent.CompletableFuture.completedFuture(false);
        }
        return current.refresh().thenApply(ok -> {
            if (!ok) {
                current.clearLocal();
                SessionManager currentSession = session;
                if (currentSession != null) {
                    currentSession.onLogout();
                }
            }
            return ok;
        });
    }

    private GmlApiClient newApi(GmlEndpoints endpoints, Http http) {
        GmlApiClient client = new GmlApiClient(endpoints, http, requestLog,
                new GmlApiClient.TokenSource() {
                    @Override
                    public String accessToken() {
                        GmlAuthService current = auth;
                        return current == null ? null : current.accessToken();
                    }

                    @Override
                    public String gameSessionToken() {
                        SessionManager current = session;
                        return current == null ? null : current.gameSessionToken();
                    }

                    @Override
                    public String hwid() {
                        GmlAuthService current = auth;
                        return current == null ? null : current.hwid();
                    }
                },
                () -> refreshForApi(),
                GmlBridgeConfig.MAX_HTTP_RESPONSE_MB.get(),
                GmlBridgeConfig.RETRY_COUNT.get(),
                GmlBridgeConfig.RETRY_BACKOFF_MS.get(),
                GmlBridgeConfig.MAX_RETRY_AFTER_SECONDS.get(),
                GmlBridgeConfig.API_TIMEOUT_MS.get(),
                GmlBridgeConfig.DOWNLOAD_TIMEOUT_MS.get(),
                GmlBridgeConfig.LOG_RESPONSE_BODIES.get());
        return client;
    }

    private Http.Settings httpSettings() {
        return new Http.Settings(
                GmlBridgeConfig.CONNECT_TIMEOUT_MS.get(),
                GmlBridgeConfig.API_TIMEOUT_MS.get(),
                GmlBridgeConfig.proxyMode(),
                GmlBridgeConfig.PROXY_URL.get(),
                GmlBridgeConfig.tlsMode(),
                GmlBridgeConfig.TRUST_STORE_PATH.get() == null || GmlBridgeConfig.TRUST_STORE_PATH.get().isBlank()
                        ? null : GmlBridgeConfig.resolveGamePath(GmlBridgeConfig.TRUST_STORE_PATH.get(), ""),
                GmlBridgeConfig.TRUST_STORE_PASSWORD.get()
        );
    }

    private void rebuildAuthlib() {
        boolean enabled = GmlBridgeConfig.AUTHLIB_ENABLED.get() && GmlBridgeConfig.AUTHLIB_BRIDGE_ENABLED.get()
                && !GmlBridgeConfig.authlibMode().equals("disabled");
        if (!enabled) {
            if (bridge != null) {
                bridge.close();
                bridge = null;
            }
            System.clearProperty(ru.gml.gmlbridge.mixin.EarlyAuthlibForwarder.TARGET_PROPERTY);
            skins = null;
            proxy = null;
            localYggdrasil = null;
            restartRequired = true;
            return;
        }
        TextureSigner signer = new TextureSigner(GmlBridgeConfig.authlibKeyDir());
        String bind = effectiveBindHost(GmlBridgeConfig.AUTHLIB_BIND_HOST.get());
        boolean hasForwarder = System.getProperty(ru.gml.gmlbridge.mixin.EarlyAuthlibForwarder.FORWARDER_PROPERTY) != null;
        int port = hasForwarder ? 0 : GmlBridgeConfig.AUTHLIB_PORT.get();
        String currentBind = bind + ":" + port;
        boolean restartBridge = bridge == null
                || !bind.equals(bridge.bindHost())
                || (port != 0 && port != bridge.port());
        if (restartBridge) {
            if (bridge != null) {
                bridge.close();
                bridge = null;
            }
            try {
                EarlyConfig early = new EarlyConfig(true, bind, port,
                        GmlBridgeConfig.authlibMode(), GmlBridgeConfig.AUTHLIB_UPSTREAM_URL.get(),
                        GmlBridgeConfig.authlibKeyDir(), GmlBridgeConfig.baseUrl(),
                        String.join(",", GmlBridgeConfig.skinDomains()),
                        GmlBridgeConfig.AUTHLIB_ALLOW_NON_LOOPBACK.get());
                bridge = AuthlibBridgeServer.create(early, signer);
                System.setProperty(ru.gml.gmlbridge.mixin.EarlyAuthlibForwarder.TARGET_PROPERTY, bridge.baseUrl());
                System.setProperty("gmlbridge.authlib.skinBase", bridgeUrl());
                if (System.getProperty(ru.gml.gmlbridge.mixin.EarlyAuthlibForwarder.FORWARDER_PROPERTY) == null) {
                    restartRequired = true;
                }
            } catch (Exception e) {
                lastError = "Authlib bridge failed to start: " + e.getMessage();
                LOG.error("Unable to start the authlib bridge", e);
                return;
            }
        }
        previousAuthlibBind = currentBind;
        authlibWasEarly = System.getProperty(ru.gml.gmlbridge.mixin.EarlyAuthlibForwarder.FORWARDER_PROPERTY) != null;
        skins = new SkinService(http, endpoints, signer, session, GmlBridgeConfig.skinCacheDir(),
                GmlBridgeConfig.SKIN_CACHE_TTL_MINUTES.get(), GmlBridgeConfig.CAPE_ENABLED.get(),
                GmlBridgeConfig.skinSource(), GmlBridgeConfig.FALLBACK_SKIN_URL.get(),
                GmlBridgeConfig.FALLBACK_CAPE_URL.get(), GmlBridgeConfig.PREFER_GML_SKINS.get(),
                GmlBridgeConfig.skinDomains());
        proxy = new YggdrasilProxy(http, endpoints, session, skins, GmlBridgeConfig.SEND_GML_HEADERS_TO_AUTHLIB.get(),
                GmlBridgeConfig.USER_AGENT.get());
        localYggdrasil = new LocalYggdrasil(session, skins);
        bridge.attach(new AuthlibBridgeServer.Context(endpoints, proxy, localYggdrasil, skins, session,
                GmlBridgeConfig.authlibMode()));
    }

    private static String effectiveBindHost(String configured) {
        if (!GmlBridgeConfig.AUTHLIB_ALLOW_NON_LOOPBACK.get()
                && (configured == null || !ru.gml.gmlbridge.config.ConfigValidator.isLoopbackHost(configured))) {
            return "127.0.0.1";
        }
        return configured == null || configured.isBlank() ? "127.0.0.1" : configured;
    }

    private void startRefreshScheduler() {
        if (!GmlBridgeConfig.AUTO_REFRESH.get()) {
            return;
        }
        refreshScheduler = Executors.newSingleThreadScheduledExecutor(
                new Executor.NamedFactory("gmlbridge-token-refresh-", true));
        refreshScheduler.scheduleWithFixedDelay(() -> {
            try {
                if (GmlBridgeConfig.AUTO_REFRESH.get() && auth.isSignedIn() && auth.shouldRefresh()) {
                    auth.refresh();
                }
            } catch (RuntimeException e) {
                LOG.debug("Automatic token refresh failed: {}", e.getClass().getSimpleName());
            }
        }, 60, 60, TimeUnit.SECONDS);
    }

    public synchronized void reload() {
        if (!initialized) {
            return;
        }
        String oldBase = endpoints == null ? "" : endpoints.baseUrl();
        try {
            Http newHttp;
            try {
                newHttp = new Http(httpSettings());
            } catch (RuntimeException e) {
                lastError = "HTTP settings are invalid: " + e.getMessage();
                return;
            }
            GmlEndpoints newEndpoints = GmlEndpoints.fromConfig();
            GmlApiClient newApi = newApi(newEndpoints, newHttp);
            auth.rebind(newApi);
            newApi.setRefreshHandler(this::refreshForApi);
            http = newHttp;
            endpoints = newEndpoints;
            api = newApi;
            if (!oldBase.equals(newEndpoints.baseUrl())) {
                restartRequired = true;
            }
            manifests = new ManifestService(api, GmlBridgeConfig.cacheDir(), GmlBridgeConfig.CACHE_ENABLED.get(),
                    GmlBridgeConfig.CACHE_MAX_AGE_MINUTES.get());
            catalog = new ModCatalogService(api, GmlBridgeConfig.cacheDir().resolve("icons"),
                    GmlBridgeConfig.CACHE_MAX_AGE_MINUTES.get());
            downloads = new PackDownloadService(api, scanner);
            installer = new GameInstaller(api);
            runtimes = new JavaRuntimeService(api, manifests, GmlBridgeConfig.configDir().resolve("runtime"));
            session.rebind(manifests);
            rebuildAuthlib();
            requestLog.setEnabled(GmlBridgeConfig.REQUEST_LOG_ENABLED.get());
            GmlBridgeConfig.writeBootstrap();
            lastError = "";
        } catch (RuntimeException e) {
            lastError = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            LOG.warn("GML Bridge reload failed: {}", lastError);
        }
    }

    public void shutdown() {
        try {
            SessionManager current = session;
            if (current != null) {
                java.util.concurrent.CompletableFuture.runAsync(current::sendFinalHeartbeat,
                        ru.gml.gmlbridge.util.Executor.api());
            }
        } catch (RuntimeException ignored) {
        }
        ScheduledExecutorService scheduler = refreshScheduler;
        if (scheduler != null) {
            scheduler.shutdownNow();
        }
        AuthlibBridgeServer currentBridge = bridge;
        if (currentBridge != null) {
            currentBridge.close();
        }
        System.clearProperty(ru.gml.gmlbridge.mixin.EarlyAuthlibForwarder.TARGET_PROPERTY);
        BridgeBootstrap.close();
    }

    public boolean initialized() {
        return initialized;
    }

    public String lastError() {
        return lastError;
    }

    public boolean restartRequired() {
        return restartRequired;
    }

    public void clearRestartRequired() {
        restartRequired = false;
    }

    public RequestLog requestLog() {
        return requestLog;
    }

    public Http http() {
        return http;
    }

    public GmlEndpoints endpoints() {
        return endpoints;
    }

    public GmlApiClient api() {
        return api;
    }

    public GmlAuthService auth() {
        return auth;
    }

    public TokenStore tokenStore() {
        return tokenStore;
    }

    public MachineIdentity machine() {
        return machine;
    }

    public ManifestService manifests() {
        return manifests;
    }

    public ModCatalogService catalog() {
        return catalog;
    }

    public LocalPackScanner scanner() {
        return scanner;
    }

    public PackDownloadService downloads() {
        return downloads;
    }

    public OptionalSelectionStore selections() {
        return selections;
    }

    public SessionManager session() {
        return session;
    }

    public GameInstaller installer() {
        return installer;
    }

    public JavaRuntimeService runtimes() {
        return runtimes;
    }

    public SkinService skins() {
        return skins;
    }

    public AuthlibBridgeServer bridge() {
        return bridge;
    }

    public String bridgeUrl() {
        String forwarder = System.getProperty(ru.gml.gmlbridge.mixin.EarlyAuthlibForwarder.FORWARDER_PROPERTY);
        if (forwarder != null && !forwarder.isBlank()) {
            return forwarder;
        }
        AuthlibBridgeServer current = bridge;
        return current == null ? "" : current.baseUrl();
    }

    public boolean authlibWasEarly() {
        return authlibWasEarly;
    }

    public Path gameDir() {
        return GmlBridgeConfig.gameDir();
    }

    public Path downloadRoot() {
        return GmlBridgeConfig.downloadRoot();
    }

    public Platform platform() {
        return GmlBridgeConfig.downloadPlatform();
    }
}
