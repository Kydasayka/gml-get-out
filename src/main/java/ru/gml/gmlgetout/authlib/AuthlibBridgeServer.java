package ru.gml.gmlgetout.authlib;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ru.gml.gmlgetout.GmlBridgeMod;
import ru.gml.gmlgetout.api.GmlEndpoints;
import ru.gml.gmlgetout.mixin.BridgeState;
import ru.gml.gmlgetout.mixin.EarlyConfig;
import ru.gml.gmlgetout.util.Json;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Local authlib-injector compatible HTTP server. It starts from the Mixin plugin before Minecraft constructs
 * YggdrasilAuthenticationService, then receives the API/skin context from the mod once NeoForge is ready.
 */
public final class AuthlibBridgeServer implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger("gmlgetout/authlib");

    public record Context(
            GmlEndpoints endpoints,
            YggdrasilProxy proxy,
            LocalYggdrasil local,
            SkinService skins,
            BridgeTokens tokens,
            String mode
    ) {
    }

    private final HttpServer server;
    private final ExecutorService executor;
    private final TextureSigner signer;
    private final String bindHost;
    private final int port;
    private final String connectHost;
    private final String baseUrl;
    private volatile Context context;
    private volatile boolean closed;

    private AuthlibBridgeServer(HttpServer server, ExecutorService executor, TextureSigner signer, String bindHost,
                                int port, String connectHost, String baseUrl) {
        this.server = server;
        this.executor = executor;
        this.signer = signer;
        this.bindHost = bindHost;
        this.port = port;
        this.connectHost = connectHost;
        this.baseUrl = baseUrl;
    }

    public static AuthlibBridgeServer create(EarlyConfig config, TextureSigner signer) throws IOException {
        InetSocketAddress address = new InetSocketAddress(config.host(), config.port());
        HttpServer server;
        try {
            server = HttpServer.create(address, 0);
        } catch (IOException bindFailure) {
            if (config.port() == 0) {
                throw bindFailure;
            }
            LOG.warn("Authlib port {} is unavailable; falling back to a random free port", config.port());
            server = HttpServer.create(new InetSocketAddress(config.host(), 0), 0);
        }
        int actualPort = server.getAddress().getPort();
        ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
        String connectHost = connectHost(config.host());
        String baseUrl = "http://" + bracket(connectHost) + ":" + actualPort;
        AuthlibBridgeServer bridge = new AuthlibBridgeServer(server, executor, signer, config.host(), actualPort,
                connectHost, baseUrl);
        server.createContext("/", bridge::handle);
        server.setExecutor(executor);
        server.start();
        LOG.info("GML authlib bridge listening on {} (connect URL {})", server.getAddress(), baseUrl);
        return bridge;
    }

    public void attach(Context context) {
        this.context = context;
        LOG.info("Authlib bridge context attached (mode={}, signedIn={})", context.mode(),
                context.tokens() != null && context.tokens().signedIn());
    }

    public Context context() {
        return context;
    }

    public String baseUrl() {
        return baseUrl;
    }

    public String bindHost() {
        return bindHost;
    }

    public int port() {
        return port;
    }

    public TextureSigner signer() {
        return signer;
    }

    private void handle(HttpExchange exchange) throws IOException {
        try {
            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().getPath();
            if (path == null || path.isEmpty()) {
                path = "/";
            }
            if (path.equals("/") || path.equals("/authlib")) {
                if (!method.equals("GET") && !method.equals("HEAD")) {
                    exchange.getResponseHeaders().set("Allow", "GET, HEAD");
                    Exchange.writeEmpty(exchange, 405);
                    return;
                }
                JsonObject metadata = metadata();
                if (method.equals("HEAD")) {
                    Exchange.writeBytes(exchange, 200, "application/json; charset=utf-8", new byte[0]);
                } else {
                    Exchange.writeJson(exchange, 200, metadata);
                }
                return;
            }
            if (path.equals("/gmlgetout/health")) {
                Exchange.writeJson(exchange, 200, health());
                return;
            }
            if (path.startsWith("/gmlgetout/skin/")) {
                Context ctx = context;
                if (ctx == null || ctx.skins() == null) {
                    Exchange.writeEmpty(exchange, 404);
                } else {
                    ctx.skins().serve(exchange, path.substring("/gmlgetout/skin/".length()));
                }
                return;
            }
            if (path.equals("/services/publickeys")) {
                JsonObject keys = new JsonObject();
                JsonArray profileKeys = new JsonArray();
                String gmlKey = System.getProperty("gmlgetout.authlib.gmlPublicKey");
                if (gmlKey != null && !gmlKey.isBlank()) {
                    profileKeys.add(publicKeyObject(gmlKey));
                }
                profileKeys.add(publicKeyObject(signer.publicBase64()));
                keys.add("profilePropertyKeys", profileKeys);
                keys.add("playerCertificateKeys", new JsonArray());
                Exchange.writeJson(exchange, 200, keys);
                return;
            }
            Context ctx = context;
            if (ctx == null) {
                Exchange.yggdrasilError(exchange, 503, "ForbiddenOperationException",
                        "GML: Get Out! is starting. Sign in through GML: Get Out! before joining a server.");
                return;
            }
            if ("disabled".equalsIgnoreCase(ctx.mode())) {
                Exchange.yggdrasilError(exchange, 503, "ForbiddenOperationException",
                        "The GML authlib bridge is disabled in the mod config.");
                return;
            }
            boolean yggdrasilPath = path.startsWith("/authserver/") || path.startsWith("/sessionserver/")
                    || path.equals("/api/profiles/minecraft") || path.startsWith("/api/profiles/minecraft/");
            if (!yggdrasilPath) {
                Exchange.writeEmpty(exchange, 404);
                return;
            }
            if ("local".equalsIgnoreCase(ctx.mode())) {
                ctx.local().handle(exchange, method, path);
            } else {
                ctx.proxy().forward(exchange, method, path);
            }
        } catch (Exception e) {
            try {
                Exchange.yggdrasilError(exchange, 500, "InternalServerError",
                        "GML authlib bridge error: " + (e.getMessage() == null ? e.getClass().getSimpleName()
                                : e.getMessage()));
            } catch (IOException ignored) {
            }
        }
    }

    private static JsonObject publicKeyObject(String base64) {
        JsonObject key = new JsonObject();
        key.addProperty("publicKey", base64);
        return key;
    }

    private JsonObject metadata() {
        JsonObject root = new JsonObject();
        JsonObject meta = new JsonObject();
        meta.addProperty("serverName", "GML: Get Out!");
        meta.addProperty("implementationName", "GML: Get Out!");
        meta.addProperty("implementationVersion", GmlBridgeMod.VERSION);
        meta.addProperty("feature.non_email_login", true);
        root.add("meta", meta);
        JsonArray domains = new JsonArray();
        Set<String> seen = new LinkedHashSet<>(List.of("127.0.0.1", "localhost"));
        Context ctx = context;
        if (ctx != null && ctx.skins() != null) {
            seen.addAll(ctx.skins().skinDomains());
        }
        if (ctx != null && ctx.endpoints() != null) {
            try {
                URI base = URI.create(ctx.endpoints().baseUrl());
                if (base.getHost() != null) {
                    seen.add(base.getHost());
                }
            } catch (RuntimeException ignored) {
            }
        }
        seen.forEach(domains::add);
        root.add("skinDomains", domains);
        root.addProperty("signaturePublickey", signer.publicPem());
        return root;
    }

    private JsonObject health() {
        JsonObject health = new JsonObject();
        health.addProperty("ok", !closed);
        health.addProperty("baseUrl", baseUrl);
        health.addProperty("bindHost", bindHost);
        health.addProperty("port", port);
        health.addProperty("mixinApplied", BridgeState.mixinApplied()
                || Boolean.parseBoolean(System.getProperty("gmlgetout.authlib.mixinApplied", "false")));
        Context ctx = context;
        health.addProperty("context", ctx != null);
        health.addProperty("mode", ctx == null ? "early" : ctx.mode());
        health.addProperty("signedIn", ctx != null && ctx.tokens() != null && ctx.tokens().signedIn());
        return health;
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        context = null;
        server.stop(0);
        executor.shutdownNow();
    }

    public static String connectHost(String bindHost) {
        if (bindHost == null || bindHost.isBlank() || bindHost.equals("0.0.0.0") || bindHost.equals("::")
                || bindHost.equals("[::]")) {
            return "127.0.0.1";
        }
        return bindHost;
    }

    private static String bracket(String host) {
        return host != null && host.contains(":") && !host.startsWith("[") ? "[" + host + "]" : host;
    }
}
