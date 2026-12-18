package ru.gml.gmlgetout.api;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import ru.gml.gmlgetout.packet.PacketRules;
import ru.gml.gmlgetout.util.CancellationToken;
import ru.gml.gmlgetout.util.Executor;
import ru.gml.gmlgetout.util.Http;
import ru.gml.gmlgetout.util.Json;
import ru.gml.gmlgetout.util.Redactor;

import java.lang.reflect.Type;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * Asynchronous GML API client with retry, Retry-After handling, one-shot refresh on 401 and a redacted request log.
 * All methods return futures; nothing blocks the caller's thread.
 */
public final class GmlApiClient {
    public interface TokenSource {
        String accessToken();

        String gameSessionToken();

        String hwid();

        /** Login/username of the signed-in profile owner, when available. */
        default String login() {
            return "";
        }

        /** UUID of the signed-in profile owner, when available. */
        default String userUuid() {
            return "";
        }
    }

    public interface RefreshHandler {
        CompletableFuture<Boolean> refresh();
    }

    public record RequestSpec(
            String method,
            URI uri,
            Object body,
            boolean authenticated,
            boolean gameSessionAuth,
            Duration timeout,
            Map<String, String> extraHeaders
    ) {
        public RequestSpec {
            extraHeaders = extraHeaders == null ? Map.of() : Map.copyOf(extraHeaders);
        }

        public static RequestSpec get(URI uri, boolean authenticated) {
            return new RequestSpec("GET", uri, null, authenticated, false, null, Map.of());
        }

        public static RequestSpec post(URI uri, Object body, boolean authenticated) {
            return new RequestSpec("POST", uri, body, authenticated, false, null, Map.of());
        }

        public static RequestSpec post(URI uri, Object body, boolean authenticated, Map<String, String> extraHeaders) {
            return new RequestSpec("POST", uri, body, authenticated, false, null, extraHeaders);
        }
    }

    private final AtomicReference<GmlEndpoints> endpoints;
    private final AtomicReference<Http> http;
    private final RequestLog requestLog;
    private final TokenSource tokenSource;
    private final AtomicReference<RefreshHandler> refreshHandler;
    private final int maxResponseBytes;
    private final int retryCount;
    private final long retryBackoffMs;
    private final int maxRetryAfterSeconds;
    private final int apiTimeoutMs;
    private final int downloadTimeoutMs;
    private final boolean logResponseBodies;
    private final Supplier<PacketRules> packetRules;

    public GmlApiClient(GmlEndpoints endpoints, Http http, RequestLog requestLog, TokenSource tokenSource,
                        RefreshHandler refreshHandler, int maxResponseMb, int retryCount, long retryBackoffMs,
                        int maxRetryAfterSeconds, int apiTimeoutMs, int downloadTimeoutMs, boolean logResponseBodies,
                        Supplier<PacketRules> packetRules) {
        this.endpoints = new AtomicReference<>(endpoints);
        this.http = new AtomicReference<>(http);
        this.requestLog = requestLog;
        this.tokenSource = tokenSource;
        this.refreshHandler = new AtomicReference<>(refreshHandler);
        this.maxResponseBytes = Math.max(1, maxResponseMb) * 1024 * 1024;
        this.retryCount = Math.max(0, retryCount);
        this.retryBackoffMs = Math.max(50, retryBackoffMs);
        this.maxRetryAfterSeconds = Math.max(0, maxRetryAfterSeconds);
        this.apiTimeoutMs = Math.max(1000, apiTimeoutMs);
        this.downloadTimeoutMs = Math.max(1000, downloadTimeoutMs);
        this.logResponseBodies = logResponseBodies;
        this.packetRules = packetRules;
    }

    public PacketRules packetRules() {
        PacketRules current = packetRules == null ? null : packetRules.get();
        return current == null ? PacketRules.defaults() : current;
    }

    public GmlEndpoints endpoints() {
        return endpoints.get();
    }

    public RequestLog requestLog() {
        return requestLog;
    }

    public TokenSource tokenSource() {
        return tokenSource;
    }

    public void rebind(GmlEndpoints endpoints, Http http) {
        this.endpoints.set(endpoints);
        this.http.set(http);
    }

    public void setRefreshHandler(RefreshHandler handler) {
        this.refreshHandler.set(handler);
    }

    public CompletableFuture<JsonObject> getJson(URI uri, boolean authenticated, CancellationToken token) {
        return execute(RequestSpec.get(uri, authenticated), token)
                .thenApply(response -> parseObject(response));
    }

    public CompletableFuture<JsonElement> getJsonElement(URI uri, boolean authenticated, CancellationToken token) {
        return execute(RequestSpec.get(uri, authenticated), token)
                .thenApply(response -> parseElement(response));
    }

    public CompletableFuture<byte[]> getBytes(URI uri, boolean authenticated, CancellationToken token) {
        return execute(RequestSpec.get(uri, authenticated), token)
                .thenApply(response -> response.body() == null ? new byte[0] : response.body());
    }

    public <T> CompletableFuture<T> get(URI uri, Type type, boolean authenticated, CancellationToken token) {
        return execute(RequestSpec.get(uri, authenticated), token)
                .thenApply(response -> parse(response, type));
    }

    public <T> CompletableFuture<T> get(URI uri, Class<T> type, boolean authenticated, CancellationToken token) {
        return execute(RequestSpec.get(uri, authenticated), token)
                .thenApply(response -> parse(response, type));
    }

    public CompletableFuture<JsonObject> postJson(URI uri, Object body, boolean authenticated, CancellationToken token) {
        return execute(RequestSpec.post(uri, body, authenticated), token)
                .thenApply(response -> parseObject(response));
    }

    public <T> CompletableFuture<T> post(URI uri, Object body, Type type, boolean authenticated,
                                         CancellationToken token) {
        return execute(RequestSpec.post(uri, body, authenticated), token)
                .thenApply(response -> parse(response, type));
    }

    public <T> CompletableFuture<T> post(URI uri, Object body, Class<T> type, boolean authenticated,
                                         CancellationToken token) {
        return execute(RequestSpec.post(uri, body, authenticated), token)
                .thenApply(response -> parse(response, type));
    }

    public <T> CompletableFuture<T> post(URI uri, Object body, Class<T> type, boolean authenticated,
                                         Map<String, String> extraHeaders, CancellationToken token) {
        return execute(RequestSpec.post(uri, body, authenticated, extraHeaders), token)
                .thenApply(response -> parse(response, type));
    }

    public <T> CompletableFuture<T> post(URI uri, Object body, Type type, boolean authenticated,
                                         Map<String, String> extraHeaders, CancellationToken token) {
        return execute(RequestSpec.post(uri, body, authenticated, extraHeaders), token)
                .thenApply(response -> parse(response, type));
    }

    /**
     * POST without the standard {@code Bearer} prefix in Authorization, using the current access token verbatim.
     * Vestalis {@code /api/v1/profiles/info} expects the raw JWT in Authorization while still using X-HWID and
     * X-Client-Signature headers.
     */
    public <T> CompletableFuture<T> postRawAuthorization(URI uri, Object body, Type type, CancellationToken token) {
        java.util.Map<String, String> headers = new java.util.LinkedHashMap<>();
        String access = tokenSource.accessToken();
        if (access != null && !access.isBlank()) {
            headers.put("Authorization", access);
        }
        return execute(new RequestSpec("POST", uri, body, false, false, null, headers), token)
                .thenApply(response -> parse(response, type));
    }

    public <T> CompletableFuture<T> exchange(String method, URI uri, Object body, Class<T> type,
                                             boolean authenticated, CancellationToken token) {
        return execute(new RequestSpec(method == null || method.isBlank() ? "GET" : method, uri, body,
                authenticated, false, null, Map.of()), token)
                .thenApply(response -> parse(response, type));
    }

    public <T> CompletableFuture<T> postGameSession(URI uri, Object body, Type type, CancellationToken token) {
        return execute(new RequestSpec("POST", uri, body, true, true, null, Map.of()), token)
                .thenApply(response -> parse(response, type));
    }

    public <T> CompletableFuture<T> postGameSession(URI uri, Object body, Class<T> type, CancellationToken token) {
        return execute(new RequestSpec("POST", uri, body, true, false, null, Map.of()), token)
                .thenApply(response -> parse(response, type));
    }

    public <T> CompletableFuture<T> postGameSession(URI uri, Object body, Class<T> type,
                                                    Map<String, String> extraHeaders, CancellationToken token) {
        return execute(new RequestSpec("POST", uri, body, true, false, null, extraHeaders), token)
                .thenApply(response -> parse(response, type));
    }

    public CompletableFuture<Http.Response> execute(RequestSpec spec, CancellationToken token) {
        CancellationToken cancellation = token == null ? CancellationToken.none() : token;
        return executeAttempt(spec, cancellation, 0, false);
    }

    private CompletableFuture<Http.Response> executeAttempt(RequestSpec spec, CancellationToken token, int attempt,
                                                            boolean refreshed) {
        if (token.isCancelled()) {
            return CompletableFuture.failedFuture(new java.util.concurrent.CancellationException("Cancelled"));
        }
        GmlEndpoints currentEndpoints = endpoints.get();
        String authToken = spec.gameSessionAuth() ? tokenSource.gameSessionToken() : tokenSource.accessToken();
        Map<String, String> headers = currentEndpoints.headers(spec.authenticated(), authToken, tokenSource.hwid());
        headers.putAll(spec.extraHeaders());
        byte[] body = spec.body() == null ? null : Json.toJson(spec.body()).getBytes(StandardCharsets.UTF_8);
        if (body != null) {
            headers.put("Content-Type", "application/json");
        }
        URI requestUri = spec.uri();
        try {
            PacketRules.Decoration decoration = packetRules().decorate(spec.method(), requestUri, headers, body,
                    tokenSource.hwid());
            headers = decoration.headers();
            requestUri = decoration.uri();
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
        Duration timeout = spec.timeout() == null ? Duration.ofMillis(apiTimeoutMs) : spec.timeout();
        Http.Request request = new Http.Request(spec.method(), requestUri, headers, body, timeout);
        long started = System.nanoTime();
        return http.get().send(request).handle((response, throwable) -> {
            long durationMs = (System.nanoTime() - started) / 1_000_000L;
            if (throwable != null) {
                Throwable cause = unwrap(throwable);
                record(request, attempt, null, durationMs, 0, null, cause, null);
                RetryPolicy.Decision decision = RetryPolicy.decide(attempt, retryCount, 0, null,
                        retryBackoffMs, maxRetryAfterSeconds, cause);
                if (decision.retry()) {
                    return CompletableFuture.<Http.Response>completedFuture(null)
                            .thenCompose(ignored -> delay(decision.delayMs()))
                            .thenCompose(ignored -> executeAttempt(spec, token, attempt + 1, refreshed));
                }
                return CompletableFuture.<Http.Response>failedFuture(cause);
            }
            record(request, attempt, response.status(), durationMs, response.body() == null ? 0 : response.body().length,
                    response.headers(), null, response);
            if (response.status() == 401 && spec.authenticated() && !refreshed) {
                RefreshHandler handler = refreshHandler.get();
                if (handler != null) {
                    return handler.refresh().thenCompose(ok -> {
                        if (!ok) {
                            return CompletableFuture.<Http.Response>failedFuture(GmlApiException.fromResponse(401,
                                    response.bodyString(), response.headers()));
                        }
                        return executeAttempt(spec, token, attempt, true);
                    });
                }
            }
            if (response.status() >= 400) {
                GmlApiException exception = GmlApiException.fromResponse(response.status(),
                        response.bodyString(), response.headers());
                RetryPolicy.Decision decision = RetryPolicy.decide(attempt, retryCount, response.status(),
                        response.headers(), retryBackoffMs, maxRetryAfterSeconds, null);
                if (decision.retry()) {
                    return delay(decision.delayMs())
                            .thenCompose(ignored -> executeAttempt(spec, token, attempt + 1, refreshed));
                }
                return CompletableFuture.<Http.Response>failedFuture(exception);
            }
            if (response.body() != null && response.body().length > maxResponseBytes) {
                return CompletableFuture.<Http.Response>failedFuture(new GmlApiException(response.status(),
                        "response_too_large", "Response exceeds the configured limit of " + maxResponseBytes + " bytes"));
            }
            return CompletableFuture.completedFuture(response);
        }).thenCompose(future -> future);
    }

    public CompletableFuture<Http.StreamResponse> stream(URI uri, boolean authenticated, CancellationToken token,
                                                         String method) {
        return stream(uri, authenticated, token, method, Map.of());
    }

    public CompletableFuture<Http.StreamResponse> stream(URI uri, boolean authenticated, CancellationToken token,
                                                         String method, Map<String, String> extraHeaders) {
        CancellationToken cancellation = token == null ? CancellationToken.none() : token;
        return streamAttempt(uri, authenticated, cancellation, method, extraHeaders, 0, false);
    }

    private CompletableFuture<Http.StreamResponse> streamAttempt(URI uri, boolean authenticated, CancellationToken token,
                                                                 String method, Map<String, String> extraHeaders,
                                                                 int attempt, boolean refreshed) {
        if (token.isCancelled()) {
            return CompletableFuture.failedFuture(new java.util.concurrent.CancellationException("Cancelled"));
        }
        String authToken = tokenSource.accessToken();
        Map<String, String> headers = endpoints.get().headers(authenticated, authToken, tokenSource.hwid());
        if (extraHeaders != null) {
            headers.putAll(extraHeaders);
        }
        URI requestUri = uri;
        try {
            PacketRules.Decoration decoration = packetRules().decorate(method == null ? "GET" : method, requestUri,
                    headers, null, tokenSource.hwid());
            headers = decoration.headers();
            requestUri = decoration.uri();
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
        Http.Request request = new Http.Request(method == null ? "GET" : method, requestUri, headers, null,
                Duration.ofMillis(downloadTimeoutMs));
        long started = System.nanoTime();
        return http.get().sendStreaming(request).handle((response, throwable) -> {
            long durationMs = (System.nanoTime() - started) / 1_000_000L;
            if (throwable != null) {
                Throwable cause = unwrap(throwable);
                record(request, attempt, null, durationMs, 0, null, cause, null);
                RetryPolicy.Decision decision = RetryPolicy.decide(attempt, retryCount, 0, null,
                        retryBackoffMs, maxRetryAfterSeconds, cause);
                if (decision.retry()) {
                    return CompletableFuture.<Http.StreamResponse>completedFuture(null)
                            .thenCompose(ignored -> delay(decision.delayMs()))
                            .thenCompose(ignored -> streamAttempt(uri, authenticated, token, method, extraHeaders,
                                    attempt + 1, refreshed));
                }
                return CompletableFuture.<Http.StreamResponse>failedFuture(cause);
            }
            record(request, attempt, response.status(), durationMs, 0, response.headers(), null, null);
            if (response.status() == 401 && authenticated && !refreshed) {
                RefreshHandler handler = refreshHandler.get();
                if (handler != null) {
                    response.close();
                    return handler.refresh().thenCompose(ok -> {
                        if (!ok) {
                            return CompletableFuture.<Http.StreamResponse>failedFuture(new GmlApiException(401,
                                    "unauthorized", "Session refresh failed"));
                        }
                        return streamAttempt(uri, authenticated, token, method, extraHeaders, attempt, true);
                    });
                }
            }
            if (response.status() >= 400) {
                String body;
                try (response) {
                    body = new String(response.body().readNBytes(64 * 1024), StandardCharsets.UTF_8);
                } catch (Exception ignored) {
                    body = "";
                }
                GmlApiException exception = GmlApiException.fromResponse(response.status(), body, response.headers());
                RetryPolicy.Decision decision = RetryPolicy.decide(attempt, retryCount, response.status(),
                        response.headers(), retryBackoffMs, maxRetryAfterSeconds, null);
                if (decision.retry()) {
                    return delay(decision.delayMs())
                            .thenCompose(ignored -> streamAttempt(uri, authenticated, token, method, extraHeaders,
                                    attempt + 1, refreshed));
                }
                return CompletableFuture.<Http.StreamResponse>failedFuture(exception);
            }
            return CompletableFuture.completedFuture(response);
        }).thenCompose(future -> future);
    }

    private void record(Http.Request request, int attempt, Integer status, long durationMs, long bytes,
                        Map<String, java.util.List<String>> responseHeaders, Throwable error, Http.Response response) {
        String preview = null;
        if (logResponseBodies && response != null && response.body() != null && response.body().length > 0) {
            String body = response.bodyString();
            if (body.length() > 4096) {
                body = body.substring(0, 4096);
            }
            preview = Redactor.json(body);
        }
        requestLog.add(request, attempt, status, durationMs, bytes, responseHeaders,
                error == null ? null : error.getClass().getSimpleName() + ": " + error.getMessage(), preview);
    }

    private static CompletableFuture<Void> delay(long millis) {
        if (millis <= 0) {
            return CompletableFuture.completedFuture(null);
        }
        return CompletableFuture.runAsync(() -> {
        }, CompletableFuture.delayedExecutor(millis, TimeUnit.MILLISECONDS, Executor.api()));
    }

    private static Throwable unwrap(Throwable throwable) {
        Throwable current = throwable;
        while ((current instanceof CompletionException || current instanceof java.util.concurrent.ExecutionException)
                && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

    private static JsonObject parseObject(Http.Response response) {
        String body = response.bodyString();
        if (body.isBlank()) {
            return new JsonObject();
        }
        JsonElement element = JsonParser.parseString(body);
        if (!element.isJsonObject()) {
            throw new GmlApiException(response.status(), "invalid_response", "Expected a JSON object");
        }
        return element.getAsJsonObject();
    }

    private static JsonElement parseElement(Http.Response response) {
        String body = response.bodyString();
        return body.isBlank() ? new JsonObject() : JsonParser.parseString(body);
    }

    private static <T> T parse(Http.Response response, Type type) {
        String body = response.bodyString();
        if (body.isBlank()) {
            return null;
        }
        return Json.fromJson(body, type);
    }

    public URI apiV1(String path) {
        return endpoints.get().apiV1(path);
    }

    public URI apiV2(String path) {
        return endpoints.get().apiV2(path);
    }

    public static AtomicInteger counter() {
        return new AtomicInteger();
    }
}
