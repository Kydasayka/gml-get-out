package ru.gml.gmlgetout.mixin;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ru.gml.gmlgetout.authlib.Exchange;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Tiny forwarder started by the Mixin plugin. It is loaded by the early Mixin class loader and cannot share objects
 * with the mod class loader, so it forwards requests to the functional bridge through a system property. This avoids
 * the authlib-before-mods ordering problem while keeping the functional bridge in the mod class loader.
 *
 * <p>It also serves the Yggdrasil public-key set. Authlib fetches this during startup, before NeoForge loads mods,
 * and it is required for signed textures: without the GML key, other players' skins are rejected as insecure.</p>
 */
public final class EarlyAuthlibForwarder implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger("gmlgetout/authlib-forwarder");
    public static final String TARGET_PROPERTY = "gmlgetout.authlib.target";
    public static final String FORWARDER_PROPERTY = "gmlgetout.authlib.forwarder";
    private static final long KEY_REFRESH_MS = Duration.ofHours(1).toMillis();

    private final HttpServer server;
    private final ExecutorService executor;
    private final String baseUrl;
    private final EarlyConfig config;
    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
    private volatile boolean closed;
    private volatile String gmlPublicKey;
    private volatile long gmlPublicKeyFetchedAt;

    private EarlyAuthlibForwarder(HttpServer server, ExecutorService executor, String baseUrl, EarlyConfig config) {
        this.server = server;
        this.executor = executor;
        this.baseUrl = baseUrl;
        this.config = config;
    }

    public static EarlyAuthlibForwarder create(EarlyConfig config) throws IOException {
        InetSocketAddress address = new InetSocketAddress(config.host(), config.port());
        HttpServer server;
        try {
            server = HttpServer.create(address, 0);
        } catch (IOException bindFailure) {
            if (config.port() == 0) {
                throw bindFailure;
            }
            LOG.warn("Authlib forwarder port {} is unavailable; using a random port", config.port());
            server = HttpServer.create(new InetSocketAddress(config.host(), 0), 0);
        }
        int port = server.getAddress().getPort();
        String connectHost = (config.host() == null || config.host().isBlank()
                || config.host().equals("0.0.0.0") || config.host().equals("::")) ? "127.0.0.1" : config.host();
        String baseUrl = "http://" + (connectHost.contains(":") ? "[" + connectHost + "]" : connectHost) + ":" + port;
        ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
        EarlyAuthlibForwarder forwarder = new EarlyAuthlibForwarder(server, executor, baseUrl, config);
        server.createContext("/", forwarder::handle);
        server.setExecutor(executor);
        server.start();
        System.setProperty(FORWARDER_PROPERTY, baseUrl);
        Runtime.getRuntime().addShutdownHook(new Thread(forwarder::close, "gmlgetout-forwarder-shutdown"));
        LOG.info("Early GML authlib forwarder listening at {}", baseUrl);
        return forwarder;
    }

    public String baseUrl() {
        return baseUrl;
    }

    private void handle(HttpExchange exchange) throws IOException {
        try {
            String path = exchange.getRequestURI().getPath();
            if (path == null || path.isEmpty()) {
                path = "/";
            }
            if (path.equals("/services/publickeys")) {
                writePublicKeys(exchange);
                return;
            }
            String target = System.getProperty(TARGET_PROPERTY);
            if (target == null || target.isBlank()) {
                Exchange.yggdrasilError(exchange, 503, "ForbiddenOperationException",
                        "GML: Get Out! is starting. Sign in through GML: Get Out! before joining a server.");
                return;
            }
            String rawQuery = exchange.getRequestURI().getRawQuery();
            URI uri = URI.create(target.replaceAll("/+$", "") + path
                    + (rawQuery == null || rawQuery.isBlank() ? "" : "?" + rawQuery));
            byte[] body = exchange.getRequestMethod().equals("POST") ? readBody(exchange) : null;
            HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofSeconds(30))
                    .method(exchange.getRequestMethod(), body == null
                            ? HttpRequest.BodyPublishers.noBody()
                            : HttpRequest.BodyPublishers.ofByteArray(body));
            copyHeader(exchange, builder, "Content-Type");
            copyHeader(exchange, builder, "Accept");
            copyHeader(exchange, builder, "User-Agent");
            HttpResponse<byte[]> response = client.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
            byte[] responseBody = response.body() == null ? new byte[0] : response.body();
            String contentType = response.headers().firstValue("Content-Type").orElse("application/json; charset=utf-8");
            String retryAfter = response.headers().firstValue("Retry-After").orElse(null);
            if (retryAfter != null) {
                exchange.getResponseHeaders().set("Retry-After", retryAfter);
            }
            Exchange.writeBytes(exchange, response.statusCode(), contentType, responseBody);
        } catch (Exception e) {
            try {
                Exchange.yggdrasilError(exchange, 503, "AuthenticationUnavailableException",
                        "GML authlib bridge is unavailable");
            } catch (IOException ignored) {
            }
        }
    }

    private void writePublicKeys(HttpExchange exchange) throws IOException {
        try {
            JsonObject keys = publicKeys();
            Exchange.writeJson(exchange, 200, keys);
        } catch (Exception e) {
            LOG.warn("Could not load the GML authlib public key: {}", e.getClass().getSimpleName());
            // A 5xx makes authlib retry the key fetch instead of caching an incomplete key set.
            Exchange.yggdrasilError(exchange, 503, "AuthenticationUnavailableException",
                    "GML authlib public key is unavailable");
        }
    }

    private synchronized JsonObject publicKeys() throws IOException, InterruptedException {
        long now = System.currentTimeMillis();
        if (gmlPublicKey == null || now - gmlPublicKeyFetchedAt > KEY_REFRESH_MS) {
            String fetched = fetchGmlPublicKey();
            if (fetched == null || fetched.isBlank()) {
                throw new IOException("GML authlib metadata did not contain a public key");
            }
            gmlPublicKey = fetched;
            gmlPublicKeyFetchedAt = now;
            System.setProperty("gmlgetout.authlib.gmlPublicKey", fetched);
        }
        JsonArray profileKeys = new JsonArray();
        profileKeys.add(keyObject(gmlPublicKey));
        String local = localPublicKey();
        if (local != null) {
            profileKeys.add(keyObject(local));
        }
        JsonObject root = new JsonObject();
        root.add("profilePropertyKeys", profileKeys);
        root.add("playerCertificateKeys", new JsonArray());
        return root;
    }

    private String fetchGmlPublicKey() throws IOException, InterruptedException {
        String upstream = config.upstreamUrl();
        if (upstream == null || upstream.isBlank()) {
            upstream = "{baseUrl}/api/v1/integrations/authlib/minecraft";
        }
        upstream = upstream.replace("{baseUrl}", config.baseUrl() == null ? "" : config.baseUrl());
        URI uri = URI.create(upstream);
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(10))
                .header("Accept", "application/json")
                .GET()
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200 || response.body() == null || response.body().isBlank()) {
            throw new IOException("GML authlib metadata returned HTTP " + response.statusCode());
        }
        JsonObject metadata = JsonParser.parseString(response.body()).getAsJsonObject();
        List<String> domains = new ArrayList<>();
        JsonElement domainElement = fieldIgnoreCase(metadata, "skinDomains");
        if (domainElement != null && domainElement.isJsonArray()) {
            for (JsonElement element : domainElement.getAsJsonArray()) {
                if (element.isJsonPrimitive()) {
                    domains.add(element.getAsString());
                }
            }
        }
        if (!domains.isEmpty()) {
            SkinDomainPolicy.addDomains(domains);
        }
        JsonElement keyElement = fieldIgnoreCase(metadata, "signaturePublickey", "signaturePublicKey",
                "signature_public_key");
        if (keyElement == null || !keyElement.isJsonPrimitive()) {
            return null;
        }
        String key = pemToBase64Der(keyElement.getAsString());
        LOG.info("Loaded the GML authlib skin key ({} skin domains)", domains.size());
        return key;
    }

    private static JsonElement fieldIgnoreCase(JsonObject object, String... names) {
        if (object == null || names == null) {
            return null;
        }
        for (String name : names) {
            JsonElement value = object.get(name);
            if (value != null) {
                return value;
            }
        }
        for (java.util.Map.Entry<String, JsonElement> entry : object.entrySet()) {
            if (entry.getKey() == null) {
                continue;
            }
            for (String name : names) {
                if (name != null && entry.getKey().equalsIgnoreCase(name)) {
                    return entry.getValue();
                }
            }
        }
        return null;
    }

    private String localPublicKey() {
        try {
            Path path = config.keyDir() == null ? null : config.keyDir().resolve("skin-signing-key.pub");
            if (path != null && Files.isRegularFile(path)) {
                return Base64.getEncoder().encodeToString(Files.readAllBytes(path));
            }
        } catch (IOException | RuntimeException e) {
            LOG.debug("Could not read the local skin public key: {}", e.getClass().getSimpleName());
        }
        return null;
    }

    private static JsonObject keyObject(String base64) {
        JsonObject key = new JsonObject();
        key.addProperty("publicKey", base64);
        return key;
    }

    private static String pemToBase64Der(String pem) {
        if (pem == null || pem.isBlank()) {
            return null;
        }
        String base64 = pem
                .replaceAll("-----BEGIN [^-]+-----", "")
                .replaceAll("-----END [^-]+-----", "")
                .replaceAll("\\s+", "");
        return base64.isBlank() ? null : base64;
    }

    private static void copyHeader(HttpExchange exchange, HttpRequest.Builder builder, String name) {
        String value = exchange.getRequestHeaders().getFirst(name);
        if (value != null && !value.isBlank()) {
            builder.header(name, value);
        }
    }

    private static byte[] readBody(HttpExchange exchange) throws IOException {
        try (InputStream input = exchange.getRequestBody()) {
            byte[] bytes = input.readNBytes(8 * 1024 * 1024 + 1);
            if (bytes.length > 8 * 1024 * 1024) {
                throw new IOException("Body too large");
            }
            return bytes;
        }
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        System.clearProperty(TARGET_PROPERTY);
        server.stop(0);
        executor.shutdownNow();
    }
}
