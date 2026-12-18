package ru.gml.gmlgetout.authlib;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ru.gml.gmlgetout.api.GmlApiException;
import ru.gml.gmlgetout.api.GmlEndpoints;
import ru.gml.gmlgetout.api.RetryPolicy;
import ru.gml.gmlgetout.packet.PacketRules;
import ru.gml.gmlgetout.util.Http;
import ru.gml.gmlgetout.util.Redactor;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/** Forwards Yggdrasil requests to the GML authlib integration and injects GML credentials. */
public final class YggdrasilProxy {
    private static final Logger LOG = LoggerFactory.getLogger("gmlgetout/authlib-proxy");

    private final Http http;
    private final GmlEndpoints endpoints;
    private final BridgeTokens tokens;
    private final SkinService skins;
    private final boolean sendHeaders;
    private final String userAgent;
    private final boolean requireGameSession;
    private final Supplier<PacketRules> packetRules;

    public YggdrasilProxy(Http http, GmlEndpoints endpoints, BridgeTokens tokens, SkinService skins,
                          boolean sendHeaders, String userAgent, boolean requireGameSession,
                          Supplier<PacketRules> packetRules) {
        this.http = http;
        this.endpoints = endpoints;
        this.tokens = tokens;
        this.skins = skins;
        this.sendHeaders = sendHeaders;
        this.userAgent = userAgent;
        this.requireGameSession = requireGameSession;
        this.packetRules = packetRules;
    }

    public void forward(HttpExchange exchange, String method, String path) throws IOException {
        if (!tokens.signedIn() && tokens.gameSessionToken() == null) {
            Exchange.yggdrasilError(exchange, 503, "ForbiddenOperationException",
                    "GML: Get Out! is not signed in. Open GML: Get Out! and sign in first.");
            return;
        }
        if (requireGameSession && path.contains("/session/minecraft/join")
                && (tokens.gameSessionToken() == null || tokens.gameSessionToken().isBlank())
                && tokens.signedIn()) {
            if (!tokens.ensureGameSession()) {
                Exchange.yggdrasilError(exchange, 403, "ForbiddenOperationException",
                        "GML game session could not be created. Open GML: Server and press Create game session.");
                return;
            }
        }
        byte[] requestBody = method.equals("POST") ? Exchange.readBody(exchange, 4 * 1024 * 1024) : null;
        if (requestBody != null && requestBody.length > 4 * 1024 * 1024) {
            Exchange.yggdrasilError(exchange, 413, "IllegalArgumentException", "Request body is too large");
            return;
        }
        boolean joinRequest = method.equals("POST") && path.endsWith("/session/minecraft/join");
        if (joinRequest) {
            // Minecraft signs the session with the launcher-provided access token and profile. In our setup
            // these belong to Prism, not to GML, so mirror authlib-injector: use the GML profile and either the
            // GML game-session token or (when the deployment does not use game sessions) the access token.
            requestBody = rewriteJoinBody(requestBody, !requireGameSession);
        }
        String rawQuery = exchange.getRequestURI().getRawQuery();
        URI upstream = endpoints.authlibUpstream(path);
        if (rawQuery != null && !rawQuery.isBlank()) {
            String base = upstream.toString();
            upstream = URI.create(base + (base.contains("?") ? "&" : "?") + rawQuery);
        }
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Accept", "application/json");
        headers.put("Content-Type", exchange.getRequestHeaders().getFirst("Content-Type") == null
                ? "application/json" : exchange.getRequestHeaders().getFirst("Content-Type"));
        headers.put("User-Agent", userAgent == null || userAgent.isBlank() ? "GMLGetOut/1.0.0" : userAgent);
        if (sendHeaders) {
            if (!joinRequest) {
                String bearer = tokens.gameSessionToken() != null && !tokens.gameSessionToken().isBlank()
                        ? tokens.gameSessionToken() : tokens.accessToken();
                if (bearer != null && !bearer.isBlank()) {
                    headers.put("Authorization", "Bearer " + bearer);
                }
            }
            if (tokens.hwid() != null && !tokens.hwid().isBlank()) {
                headers.put("X-HWID", tokens.hwid());
            }
            if (tokens.launchSessionId() != null && !tokens.launchSessionId().isBlank()) {
                headers.put("X-GML-Launch-Session-Id", tokens.launchSessionId());
            }
            if (tokens.runtimePostureDigest() != null && !tokens.runtimePostureDigest().isBlank()) {
                headers.put("X-GML-Runtime-Posture-Digest", tokens.runtimePostureDigest());
            }
            headers.put("X-GML-Launcher-Revision", String.valueOf(endpoints.settings().launcherRevision()));
            if (endpoints.settings().launcherChannel() != null && !endpoints.settings().launcherChannel().isBlank()) {
                headers.put("X-GML-Launcher-Channel", endpoints.settings().launcherChannel());
            }
            if (endpoints.settings().rid() != null && !endpoints.settings().rid().isBlank()) {
                headers.put("X-GML-Launcher-Rid", endpoints.settings().rid());
            }
        }
        int attempts = 3;
        boolean authRetried = false;
        boolean joinAccessTokenTried = false;
        boolean joinSessionRetried = false;
        for (int attempt = 0; attempt < attempts; attempt++) {
            try {
                URI attemptUri = upstream;
                Map<String, String> attemptHeaders = headers;
                PacketRules rules = packetRules == null ? null : packetRules.get();
                if (rules != null) {
                    PacketRules.Decoration decoration = rules.decorate(method, upstream, headers, requestBody,
                            tokens.hwid());
                    attemptUri = decoration.uri();
                    attemptHeaders = decoration.headers();
                }
                Http.Response response = http.send(new Http.Request(method, attemptUri, attemptHeaders, requestBody,
                        Duration.ofSeconds(30))).join();
                if (response.status() == 401) {
                    if (joinRequest && !joinAccessTokenTried) {
                        // The GML deployment may accept the account access token instead of a game-session token.
                        joinAccessTokenTried = true;
                        requestBody = rewriteJoinBody(requestBody, true);
                        attempt--;
                        continue;
                    }
                    if (joinRequest && requireGameSession && !joinSessionRetried) {
                        joinSessionRetried = true;
                        String before = tokens.gameSessionToken();
                        if (tokens.ensureGameSession() && before != null
                                && !before.equals(tokens.gameSessionToken())) {
                            requestBody = rewriteJoinBody(requestBody, false);
                            attempt--;
                            continue;
                        }
                    }
                    if (!joinRequest && !authRetried) {
                        authRetried = true;
                        if (tokens.refresh()) {
                            headers.remove("Authorization");
                            String bearer = tokens.gameSessionToken() != null && !tokens.gameSessionToken().isBlank()
                                    ? tokens.gameSessionToken() : tokens.accessToken();
                            if (bearer != null && !bearer.isBlank() && sendHeaders) {
                                headers.put("Authorization", "Bearer " + bearer);
                            }
                            attempt--;
                            continue;
                        }
                    }
                }
                if (response.status() == 429 || response.status() >= 500) {
                    RetryPolicy.Decision decision = RetryPolicy.decide(attempt, attempts - 1, response.status(),
                            response.headers(), 500, 60, null);
                    if (decision.retry()) {
                        sleep(decision.delayMs());
                        continue;
                    }
                }
                String body = response.bodyString();
                if (joinRequest) {
                    LOG.info("Minecraft join forwarded to GML authlib: HTTP {} ({})", response.status(),
                            response.status() == 204 ? "session accepted" : "rejected");
                }
                if (response.status() == 200 && path.startsWith("/sessionserver/session/minecraft/profile/")) {
                    body = enrichProfile(body, path);
                }
                if (response.status() >= 400 && !isYggdrasilError(body)) {
                    JsonObject error = new JsonObject();
                    error.addProperty("error", response.status() == 403 ? "ForbiddenOperationException"
                            : "InvalidCredentialsException");
                    error.addProperty("errorMessage", "GML authlib upstream returned HTTP " + response.status());
                    body = error.toString();
                }
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", response.header("Content-Type") == null
                        ? "application/json; charset=utf-8" : response.header("Content-Type"));
                String cacheControl = response.header("Cache-Control");
                if (cacheControl != null) {
                    exchange.getResponseHeaders().set("Cache-Control", cacheControl);
                }
                String retryAfter = response.header("Retry-After");
                if (retryAfter != null) {
                    exchange.getResponseHeaders().set("Retry-After", retryAfter);
                }
                exchange.sendResponseHeaders(response.status(), bytes.length);
                try (var output = exchange.getResponseBody()) {
                    output.write(bytes);
                } finally {
                    exchange.close();
                }
                return;
            } catch (Exception e) {
                if (attempt + 1 < attempts && isRetryable(e)) {
                    sleep(Math.min(30_000, 500L << attempt));
                    continue;
                }
                LOG.debug("Authlib upstream request failed: {} {}", method, Redactor.url(upstream));
                Exchange.yggdrasilError(exchange, 503, "AuthenticationUnavailableException",
                        "GML authlib upstream is unavailable");
                return;
            }
        }
        Exchange.yggdrasilError(exchange, 503, "AuthenticationUnavailableException",
                "GML authlib upstream is unavailable");
    }

    private byte[] rewriteJoinBody(byte[] requestBody, boolean preferAccessToken) {
        if (requestBody == null || requestBody.length == 0) {
            return requestBody;
        }
        try {
            JsonElement parsed = JsonParser.parseString(new String(requestBody, StandardCharsets.UTF_8));
            if (!parsed.isJsonObject()) {
                return requestBody;
            }
            JsonObject join = parsed.getAsJsonObject();
            String token = preferAccessToken ? tokens.accessToken() : tokens.gameSessionToken();
            boolean gameSession = !preferAccessToken && token != null && !token.isBlank();
            if (token == null || token.isBlank()) {
                token = tokens.accessToken();
            }
            if (token != null && !token.isBlank()) {
                join.addProperty("accessToken", token);
            }
            BridgeTokens.PlayerInfo player = tokens.player();
            if (player != null && player.uuid() != null) {
                join.addProperty("selectedProfile", player.uuidNoDashes());
                LOG.info("Minecraft join rewritten for GML profile {} ({}) using the {} token",
                        player.name(), player.uuidNoDashes(), gameSession ? "game-session" : "access");
            }
            return join.toString().getBytes(StandardCharsets.UTF_8);
        } catch (RuntimeException e) {
            LOG.debug("Could not rewrite the Minecraft join body: {}", e.getClass().getSimpleName());
            return requestBody;
        }
    }

    private String enrichProfile(String body, String path) {
        if (skins == null) {
            return body;
        }
        try {
            String id = path.substring(path.lastIndexOf('/') + 1);
            UUID uuid = parseUuid(id);
            return skins.enrichProfileJson(body, uuid, tokens.profileSlug());
        } catch (RuntimeException e) {
            return body;
        }
    }

    private static boolean isYggdrasilError(String body) {
        try {
            JsonObject object = JsonParser.parseString(body).getAsJsonObject();
            return object.has("error");
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static UUID parseUuid(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String clean = value.replace("-", "");
        if (clean.length() != 32) {
            return null;
        }
        return new UUID(Long.parseUnsignedLong(clean.substring(0, 16), 16),
                Long.parseUnsignedLong(clean.substring(16), 16));
    }

    private static boolean isRetryable(Exception e) {
        return e instanceof java.io.IOException || e instanceof java.util.concurrent.TimeoutException
                || e instanceof GmlApiException api && (api.statusCode() == 429 || api.statusCode() >= 500);
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(Math.max(0, millis));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public List<String> skinDomains() {
        return skins == null ? List.of() : skins.skinDomains();
    }
}
