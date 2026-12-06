package ru.gml.gmlgetout.util;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ru.gml.gmlgetout.config.ConfigValidator;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Thin java.net.http wrapper. One request per call; retry and auth refresh are handled by GmlApiClient so downloads
 * and JSON calls share exactly the same transport policy.
 */
public final class Http {
    private static final Logger LOG = LoggerFactory.getLogger("gmlgetout/http");

    public record Settings(
            int connectTimeoutMs,
            int apiTimeoutMs,
            String proxyMode,
            String proxyUrl,
            String tlsMode,
            Path trustStorePath,
            String trustStorePassword
    ) {
    }

    public record Request(String method, URI uri, Map<String, String> headers, byte[] body, Duration timeout) {
        public static Request get(URI uri, Map<String, String> headers, Duration timeout) {
            return new Request("GET", uri, headers, null, timeout);
        }

        public static Request post(URI uri, Map<String, String> headers, byte[] body, Duration timeout) {
            return new Request("POST", uri, headers, body, timeout);
        }
    }

    public record Response(int status, URI uri, Map<String, List<String>> headers, byte[] body, long durationMs) {
        public String bodyString() {
            return body == null ? "" : new String(body, java.nio.charset.StandardCharsets.UTF_8);
        }

        public String header(String name) {
            if (headers == null || name == null) {
                return null;
            }
            for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
                if (entry.getKey().equalsIgnoreCase(name) && !entry.getValue().isEmpty()) {
                    return entry.getValue().get(0);
                }
            }
            return null;
        }
    }

    public record StreamResponse(int status, URI uri, Map<String, List<String>> headers, InputStream body, long durationMs)
            implements AutoCloseable {
        public String header(String name) {
            if (headers == null || name == null) {
                return null;
            }
            for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
                if (entry.getKey().equalsIgnoreCase(name) && !entry.getValue().isEmpty()) {
                    return entry.getValue().get(0);
                }
            }
            return null;
        }

        @Override
        public void close() {
            if (body != null) {
                try {
                    body.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    private final HttpClient client;
    private final Settings settings;

    public Http(Settings settings) {
        this.settings = settings;
        this.client = buildClient(settings);
    }

    public Settings settings() {
        return settings;
    }

    public CompletableFuture<Response> send(Request request) {
        long started = System.nanoTime();
        HttpRequest httpRequest = toRequest(request);
        return client.sendAsync(httpRequest, HttpResponse.BodyHandlers.ofByteArray())
                .thenApply(response -> new Response(response.statusCode(), response.uri(),
                        response.headers().map(), response.body(),
                        (System.nanoTime() - started) / 1_000_000L));
    }

    public CompletableFuture<StreamResponse> sendStreaming(Request request) {
        long started = System.nanoTime();
        HttpRequest httpRequest = toRequest(request);
        return client.sendAsync(httpRequest, HttpResponse.BodyHandlers.ofInputStream())
                .thenApply(response -> new StreamResponse(response.statusCode(), response.uri(),
                        response.headers().map(), response.body(),
                        (System.nanoTime() - started) / 1_000_000L));
    }

    private HttpRequest toRequest(Request request) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(request.uri());
        Duration timeout = request.timeout() == null
                ? Duration.ofMillis(settings.apiTimeoutMs())
                : request.timeout();
        builder.timeout(timeout);
        if (request.headers() != null) {
            request.headers().forEach((name, value) -> {
                if (name == null || value == null || name.isBlank()) {
                    return;
                }
                String lower = name.toLowerCase(java.util.Locale.ROOT);
                if (lower.equals("host") || lower.equals("content-length") || lower.equals("connection")) {
                    return;
                }
                try {
                    builder.header(name, value);
                } catch (IllegalArgumentException ignored) {
                    // Restricted header from a user config: skip instead of failing the whole request.
                }
            });
        }
        String method = request.method() == null ? "GET" : request.method().toUpperCase(java.util.Locale.ROOT);
        HttpRequest.BodyPublisher publisher = request.body() == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofByteArray(request.body());
        builder.method(method, publisher);
        return builder.build();
    }

    private static HttpClient buildClient(Settings settings) {
        HttpClient.Builder builder = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.max(1000, settings.connectTimeoutMs())))
                .followRedirects(HttpClient.Redirect.NEVER)
                .version(HttpClient.Version.HTTP_2);

        String proxyMode = settings.proxyMode() == null ? "system" : settings.proxyMode().toLowerCase(java.util.Locale.ROOT);
        switch (proxyMode) {
            case "none" -> builder.proxy(new NoProxySelector());
            case "custom" -> builder.proxy(parseProxy(settings.proxyUrl()));
            default -> {
                // Keep the JVM/system proxy selector.
            }
        }

        String tlsMode = settings.tlsMode() == null ? "system" : settings.tlsMode().toLowerCase(java.util.Locale.ROOT);
        switch (tlsMode) {
            case "insecure" -> {
                LOG.warn("TLS verification is DISABLED (tlsMode=insecure). Use this only for a local development backend.");
                System.setProperty("jdk.internal.httpclient.disableHostnameVerification", "true");
                builder.sslContext(insecureContext());
                SSLParameters parameters = new SSLParameters();
                parameters.setEndpointIdentificationAlgorithm(null);
                builder.sslParameters(parameters);
            }
            case "custom" -> {
                if (settings.trustStorePath() == null || !Files.isRegularFile(settings.trustStorePath())) {
                    throw new IllegalStateException("tlsMode=custom requires an existing trustStorePath");
                }
                builder.sslContext(customContext(settings.trustStorePath(), settings.trustStorePassword()));
            }
            default -> {
                // JVM default trust store.
            }
        }
        return builder.build();
    }

    private static ProxySelector parseProxy(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("proxyMode=custom requires proxyUrl");
        }
        String normalized = value.contains("://") ? value : "http://" + value;
        try {
            URI uri = URI.create(normalized);
            if (uri.getHost() == null) {
                throw new IllegalArgumentException("Missing proxy host");
            }
            int port = uri.getPort() > 0 ? uri.getPort() : 8080;
            return ProxySelector.of(new InetSocketAddress(uri.getHost(), port));
        } catch (RuntimeException e) {
            throw new IllegalStateException("Invalid proxyUrl: " + value, e);
        }
    }

    private static SSLContext insecureContext() {
        try {
            TrustManager[] trustAll = new TrustManager[]{new X509TrustManager() {
                @Override
                public void checkClientTrusted(X509Certificate[] chain, String authType) {
                }

                @Override
                public void checkServerTrusted(X509Certificate[] chain, String authType) {
                }

                @Override
                public X509Certificate[] getAcceptedIssuers() {
                    return new X509Certificate[0];
                }
            }};
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, trustAll, new SecureRandom());
            return context;
        } catch (Exception e) {
            throw new IllegalStateException("Unable to create insecure TLS context", e);
        }
    }

    private static SSLContext customContext(Path trustStorePath, String password) {
        try {
            char[] chars = password == null ? new char[0] : password.toCharArray();
            KeyStore keyStore = KeyStore.getInstance(KeyStore.getDefaultType());
            try (InputStream input = Files.newInputStream(trustStorePath)) {
                keyStore.load(input, chars);
            }
            TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            factory.init(keyStore);
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, factory.getTrustManagers(), new SecureRandom());
            return context;
        } catch (Exception e) {
            throw new IllegalStateException("Unable to load custom trust store", e);
        }
    }

    public static boolean validProxy(String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        String normalized = value.contains("://") ? value : "http://" + value;
        try {
            URI uri = URI.create(normalized);
            return uri.getHost() != null && ConfigValidator.isHttpUrl(normalized);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** A ProxySelector that always returns NO_PROXY, avoiding reliance on ProxySelector.of(null). */
    private static final class NoProxySelector extends ProxySelector {
        @Override
        public List<Proxy> select(URI uri) {
            return List.of(Proxy.NO_PROXY);
        }

        @Override
        public void connectFailed(URI uri, java.net.SocketAddress sa, IOException ioe) {
        }
    }

    public static Map<String, String> copyHeaders(Map<String, String> headers) {
        return headers == null ? Map.of() : new LinkedHashMap<>(headers);
    }
}
