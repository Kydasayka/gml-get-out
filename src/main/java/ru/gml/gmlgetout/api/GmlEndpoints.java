package ru.gml.gmlgetout.api;

import ru.gml.gmlgetout.config.GmlBridgeConfig;
import ru.gml.gmlgetout.util.Platform;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Builds every GML endpoint from configuration. No URL is hard-coded in callers; paths are overrideable and may be
 * absolute URLs when a deployment uses a separate host.
 */
public final class GmlEndpoints {
    public record Settings(
            String baseUrl,
            String apiV1Prefix,
            String apiV2Prefix,
            int launcherRevision,
            String launcherChannel,
            String launcherVersion,
            String userAgent,
            String rid,
            String loginPath,
            String sessionPath,
            String refreshChallengePath,
            String refreshVerifyPath,
            String proofChallengePath,
            String gameSessionPath,
            String runtimeHeartbeatPath,
            String logoutPath,
            String devicesPath,
            String authlibUpstreamUrl,
            String profileTexturesPath,
            String profileCapePath,
            Map<String, String> customHeaders,
            Map<String, String> customQueryParams,
            String catalogMode,
            String profileListPath,
            String profileInfoPath,
            String profileFilePath
    ) {
        public Settings {
            Objects.requireNonNull(baseUrl, "baseUrl");
            while (baseUrl.endsWith("/")) {
                baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
            }
            customHeaders = customHeaders == null ? Map.of() : Map.copyOf(customHeaders);
            customQueryParams = customQueryParams == null ? Map.of() : Map.copyOf(customQueryParams);
            catalogMode = catalogMode == null || catalogMode.isBlank() ? "gml"
                    : catalogMode.trim().toLowerCase(Locale.ROOT);
            profileListPath = profileListPath == null || profileListPath.isBlank()
                    ? "/api/v1/profiles" : profileListPath.trim();
            profileInfoPath = profileInfoPath == null || profileInfoPath.isBlank()
                    ? "/api/v1/profiles/info" : profileInfoPath.trim();
            profileFilePath = profileFilePath == null || profileFilePath.isBlank()
                    ? "/api/v1/file/{sourceId}" : profileFilePath.trim();
        }

        /** Backwards-compatible constructor for the original GML endpoint settings. */
        public Settings(String baseUrl, String apiV1Prefix, String apiV2Prefix, int launcherRevision,
                        String launcherChannel, String launcherVersion, String userAgent, String rid,
                        String loginPath, String sessionPath, String refreshChallengePath,
                        String refreshVerifyPath, String proofChallengePath, String gameSessionPath,
                        String runtimeHeartbeatPath, String logoutPath, String devicesPath,
                        String authlibUpstreamUrl, String profileTexturesPath, String profileCapePath,
                        Map<String, String> customHeaders, Map<String, String> customQueryParams) {
            this(baseUrl, apiV1Prefix, apiV2Prefix, launcherRevision, launcherChannel, launcherVersion,
                    userAgent, rid, loginPath, sessionPath, refreshChallengePath, refreshVerifyPath,
                    proofChallengePath, gameSessionPath, runtimeHeartbeatPath, logoutPath, devicesPath,
                    authlibUpstreamUrl, profileTexturesPath, profileCapePath, customHeaders, customQueryParams,
                    "gml", "/api/v1/profiles", "/api/v1/profiles/info", "/api/v1/file/{sourceId}");
        }
    }

    private final Settings settings;

    public GmlEndpoints(Settings settings) {
        this.settings = settings;
    }

    public static GmlEndpoints fromConfig() {
        return new GmlEndpoints(new Settings(
                GmlBridgeConfig.baseUrl(),
                GmlBridgeConfig.apiV1Prefix(),
                GmlBridgeConfig.apiV2Prefix(),
                GmlBridgeConfig.LAUNCHER_REVISION.get(),
                GmlBridgeConfig.LAUNCHER_CHANNEL.get(),
                GmlBridgeConfig.LAUNCHER_VERSION.get(),
                GmlBridgeConfig.USER_AGENT.get(),
                GmlBridgeConfig.platform().rid(),
                GmlBridgeConfig.LOGIN_PATH.get(),
                GmlBridgeConfig.SESSION_PATH.get(),
                GmlBridgeConfig.REFRESH_CHALLENGE_PATH.get(),
                GmlBridgeConfig.REFRESH_VERIFY_PATH.get(),
                GmlBridgeConfig.PROOF_CHALLENGE_PATH.get(),
                GmlBridgeConfig.GAME_SESSION_PATH.get(),
                GmlBridgeConfig.RUNTIME_HEARTBEAT_PATH.get(),
                GmlBridgeConfig.LOGOUT_PATH.get(),
                GmlBridgeConfig.DEVICES_PATH.get(),
                GmlBridgeConfig.AUTHLIB_UPSTREAM_URL.get(),
                GmlBridgeConfig.PROFILE_TEXTURES_PATH.get(),
                GmlBridgeConfig.PROFILE_CAPE_PATH.get(),
                GmlBridgeConfig.customHeaders(),
                GmlBridgeConfig.customQueryParams(),
                GmlBridgeConfig.catalogMode(),
                GmlBridgeConfig.PROFILE_LIST_PATH.get(),
                GmlBridgeConfig.PROFILE_INFO_PATH.get(),
                GmlBridgeConfig.PROFILE_FILE_PATH.get()
        ));
    }

    public Settings settings() {
        return settings;
    }

    public String baseUrl() {
        return settings.baseUrl();
    }

    public URI login() {
        return configured(settings.loginPath());
    }

    public URI session() {
        return configured(settings.sessionPath());
    }

    public URI refreshChallenge() {
        return configured(settings.refreshChallengePath());
    }

    public URI refreshVerify() {
        return configured(settings.refreshVerifyPath());
    }

    public URI proofChallenge() {
        return configured(settings.proofChallengePath());
    }

    public URI gameSession() {
        return configured(settings.gameSessionPath());
    }

    public URI runtimeHeartbeat() {
        return configured(settings.runtimeHeartbeatPath());
    }

    public URI logout() {
        return configured(settings.logoutPath());
    }

    public URI devices() {
        return configured(settings.devicesPath());
    }

    public URI catalog() {
        return withQuery(apiV2("/profiles/catalog"), Map.of("artwork", "1"));
    }

    public URI manifest(String slug) {
        return apiV2("/profiles/" + encode(slug) + "/manifest");
    }

    public URI javaRuntimes(String slug, String manifestId, Platform platform) {
        Map<String, String> query = new LinkedHashMap<>();
        query.put("manifestId", manifestId);
        query.put("platform", platform.platformId());
        return withQuery(apiV2("/profiles/" + encode(slug) + "/java-runtimes/manifest"), query);
    }

    public URI file(String slug, String sourceId, String manifestId) {
        if (vestalisCatalog()) {
            return profileFile(sourceId);
        }
        Map<String, String> query = new LinkedHashMap<>();
        if (manifestId != null && !manifestId.isBlank()) {
            query.put("manifestId", manifestId);
        }
        return withQuery(apiV2("/profiles/" + encode(slug) + "/files/" + encode(sourceId)), query);
    }

    public String catalogMode() {
        return settings.catalogMode();
    }

    public boolean vestalisCatalog() {
        return "vestalis".equals(settings.catalogMode());
    }

    public URI profileList() {
        return configured(settings.profileListPath());
    }

    public URI profileInfo() {
        return configured(settings.profileInfoPath());
    }

    public URI profileFile(String sourceId) {
        String encoded = encode(sourceId);
        String expanded = settings.profileFilePath()
                .replace("{baseUrl}", baseUrl())
                .replace("{sourceId}", encoded)
                .replace("{hash}", encoded);
        return configured(expanded);
    }

    public URI artwork(String slug, String revision, String role, String hash) {
        return apiV2("/profiles/" + encode(slug) + "/artwork/" + encode(revision) + "/" + encode(role) + "/" + encode(hash));
    }

    public URI modIcon(String slug, String sourceId, String manifestId) {
        Map<String, String> query = new LinkedHashMap<>();
        if (manifestId != null && !manifestId.isBlank()) {
            query.put("manifestId", manifestId);
        }
        return withQuery(apiV2("/profiles/" + encode(slug) + "/mod-catalog/icons/" + encode(sourceId)), query);
    }

    public URI authlibUpstream() {
        return authlibUpstream("/");
    }

    public URI authlibUpstream(String suffix) {
        String base = settings.authlibUpstreamUrl();
        if (base == null || base.isBlank()) {
            base = GmlBridgeConfig.DEFAULT_UPSTREAM;
        }
        base = base.replace("{baseUrl}", baseUrl());
        URI baseUri = parse(base, "authlibUpstreamUrl");
        String path = baseUri.getRawPath();
        String normalizedSuffix = suffix == null ? "" : suffix;
        if (normalizedSuffix.startsWith("/")) {
            normalizedSuffix = normalizedSuffix.substring(1);
        }
        String joined = path == null || path.isBlank() ? normalizedSuffix : path.replaceAll("/+$", "") + "/" + normalizedSuffix;
        return rebuild(baseUri, joined, baseUri.getQuery());
    }

    public URI skin(String uuid, String slug, String name) {
        return media(settings.profileTexturesPath(), uuid, slug, name);
    }

    public URI cape(String uuid, String slug, String name) {
        return media(settings.profileCapePath(), uuid, slug, name);
    }

    private URI media(String template, String uuid, String slug, String name) {
        String expanded = template == null ? "" : template
                .replace("{uuid}", encode(uuid == null ? "" : uuid))
                .replace("{uuidRaw}", encode(uuid == null ? "" : uuid.replace("-", "")))
                .replace("{slug}", encode(slug == null ? "" : slug))
                .replace("{name}", encode(name == null ? "" : name))
                .replace("{baseUrl}", baseUrl());
        if (expanded.startsWith("http://") || expanded.startsWith("https://")) {
            return applyCustomQuery(parse(expanded, "media URL"));
        }
        return configured(expanded);
    }

    public URI apiV1(String path) {
        return configured(join(settings.apiV1Prefix(), path));
    }

    public URI apiV2(String path) {
        return configured(join(settings.apiV2Prefix(), path));
    }

    public URI configured(String pathOrUrl) {
        if (pathOrUrl == null || pathOrUrl.isBlank()) {
            throw new IllegalArgumentException("Endpoint path is empty");
        }
        String expanded = pathOrUrl.replace("{baseUrl}", baseUrl());
        if (expanded.startsWith("http://") || expanded.startsWith("https://")) {
            return applyCustomQuery(parse(expanded, "endpoint URL"));
        }
        String path = expanded.startsWith("/") ? expanded : "/" + expanded;
        return applyCustomQuery(parse(baseUrl() + path, "endpoint URL"));
    }

    public Map<String, String> headers(boolean authenticated, String token, String hwid) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.putAll(settings.customHeaders());
        headers.put("Accept", "application/json");
        headers.put("User-Agent", blank(settings.userAgent()) ? GmlBridgeConfig.DEFAULT_USER_AGENT : settings.userAgent());
        headers.put("X-GML-Launcher-Revision", String.valueOf(settings.launcherRevision()));
        if (!blank(settings.launcherChannel())) {
            headers.put("X-GML-Launcher-Channel", settings.launcherChannel());
        }
        if (!blank(settings.rid())) {
            headers.put("X-GML-Launcher-Rid", settings.rid());
        }
        if (!blank(hwid)) {
            headers.put("X-HWID", hwid);
        }
        if (authenticated && !blank(token)) {
            headers.put("Authorization", "Bearer " + token);
        }
        return headers;
    }

    public URI withQuery(URI uri, Map<String, String> query) {
        if (query == null || query.isEmpty()) {
            return uri;
        }
        StringBuilder builder = new StringBuilder(uri.getRawQuery() == null ? "" : uri.getRawQuery());
        query.forEach((key, value) -> {
            if (value == null) {
                return;
            }
            if (!builder.isEmpty()) {
                builder.append('&');
            }
            builder.append(encode(key)).append('=').append(encode(value));
        });
        return rebuild(uri, uri.getRawPath(), builder.toString());
    }

    public URI applyCustomQuery(URI uri) {
        if (settings.customQueryParams().isEmpty()) {
            return uri;
        }
        Map<String, String> missing = new LinkedHashMap<>();
        settings.customQueryParams().forEach((key, value) -> {
            if (!containsQueryKey(uri, key)) {
                missing.put(key, value);
            }
        });
        return withQuery(uri, missing);
    }

    private static boolean containsQueryKey(URI uri, String key) {
        String query = uri.getRawQuery();
        if (query == null || query.isEmpty()) {
            return false;
        }
        String encoded = encode(key);
        for (String part : query.split("&")) {
            if (part.equals(encoded) || part.startsWith(encoded + "=")) {
                return true;
            }
        }
        return false;
    }

    private static URI rebuild(URI base, String path, String rawQuery) {
        try {
            StringBuilder value = new StringBuilder();
            value.append(base.getScheme()).append("://").append(base.getRawAuthority())
                    .append(path == null || path.isEmpty() ? "/" : path);
            if (rawQuery != null && !rawQuery.isEmpty()) {
                value.append('?').append(rawQuery);
            }
            return new URI(value.toString());
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("Invalid URI", e);
        }
    }

    private static URI parse(String value, String what) {
        try {
            URI uri = new URI(value);
            if (uri.getScheme() == null || uri.getHost() == null) {
                throw new IllegalArgumentException(what + " is not an absolute URL: " + value);
            }
            return uri;
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException(what + " is invalid: " + value, e);
        }
    }

    private static String join(String prefix, String path) {
        String left = prefix == null ? "" : prefix;
        String right = path == null ? "" : path;
        if (left.endsWith("/")) {
            left = left.substring(0, left.length() - 1);
        }
        if (!right.startsWith("/")) {
            right = "/" + right;
        }
        return left + right;
    }

    public static String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
