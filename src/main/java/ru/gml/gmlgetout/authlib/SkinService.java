package ru.gml.gmlgetout.authlib;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ru.gml.gmlgetout.api.GmlEndpoints;
import ru.gml.gmlgetout.mixin.BridgeState;
import ru.gml.gmlgetout.util.Http;
import ru.gml.gmlgetout.util.IO;
import ru.gml.gmlgetout.util.Json;
import ru.gml.gmlgetout.util.TimeFormat;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Resolves GML skin/cape media, caches it, and signs textures properties with the local RSA key. */
public final class SkinService {
    private static final Logger LOG = LoggerFactory.getLogger("gmlgetout/skins");

    private record Media(String skinUrl, String capeUrl, boolean slim, byte[] skinBytes, byte[] capeBytes,
                         String contentType) {
        static Media empty() {
            return new Media(null, null, false, null, null, null);
        }

        boolean hasAnything() {
            return skinUrl != null || capeUrl != null || skinBytes != null || capeBytes != null;
        }
    }

    private static final class CacheEntry {
        int schemaVersion = 1;
        String fetchedAt;
        String skinUrl;
        String capeUrl;
        boolean slim;
    }

    private final Http http;
    private final GmlEndpoints endpoints;
    private final TextureSigner signer;
    private final BridgeTokens tokens;
    private final Path cacheDir;
    private final int ttlMinutes;
    private final boolean capeEnabled;
    private final String source;
    private final String fallbackSkin;
    private final String fallbackCape;
    private final boolean preferGml;
    private final Set<String> configuredDomains;

    public SkinService(Http http, GmlEndpoints endpoints, TextureSigner signer, BridgeTokens tokens, Path cacheDir,
                       int ttlMinutes, boolean capeEnabled, String source, String fallbackSkin, String fallbackCape,
                       boolean preferGml, List<String> configuredDomains) {
        this.http = http;
        this.endpoints = endpoints;
        this.signer = signer;
        this.tokens = tokens;
        this.cacheDir = cacheDir;
        this.ttlMinutes = Math.max(1, ttlMinutes);
        this.capeEnabled = capeEnabled;
        this.source = source == null ? "gml" : source.toLowerCase(Locale.ROOT);
        this.fallbackSkin = fallbackSkin == null ? "" : fallbackSkin.trim();
        this.fallbackCape = fallbackCape == null ? "" : fallbackCape.trim();
        this.preferGml = preferGml;
        this.configuredDomains = configuredDomains == null ? Set.of() : new LinkedHashSet<>(configuredDomains);
    }

    public JsonObject textureProperty(UUID uuid, String name, String slug) {
        if (uuid == null || source.equals("none") || source.equals("mojang")) {
            return null;
        }
        Media media = resolve(uuid, name, slug);
        if (media == null || !media.hasAnything()) {
            return null;
        }
        String skinUrl = media.skinUrl();
        String capeUrl = media.capeUrl();
        if (skinUrl == null && media.skinBytes() != null) {
            skinUrl = localUrl("skin-" + uuid + ".png");
        }
        if (capeUrl == null && media.capeBytes() != null) {
            capeUrl = localUrl("cape-" + uuid + ".png");
        }
        if (skinUrl == null && fallbackSkin.startsWith("http")) {
            skinUrl = fallbackSkin;
        }
        if (capeUrl == null && fallbackCape.startsWith("http")) {
            capeUrl = fallbackCape;
        }
        if (skinUrl == null && capeUrl == null) {
            return null;
        }
        return signer.texturesProperty(uuid.toString().replace("-", ""), name,
                allowedUrl(skinUrl), allowedUrl(capeUrl), media.slim());
    }

    public String enrichProfileJson(String body, UUID uuid, String slug) {
        if (body == null || body.isBlank() || uuid == null) {
            return body;
        }
        try {
            JsonObject profile = JsonParser.parseString(body).getAsJsonObject();
            if (!preferGml && hasTextures(profile)) {
                return body;
            }
            String name = Json.optString(profile, "name", "");
            JsonObject property = textureProperty(uuid, name, slug);
            if (property == null) {
                return body;
            }
            TextureSigner.addProperty(profile, property);
            return Json.COMPACT.toJson(profile);
        } catch (RuntimeException e) {
            return body;
        }
    }

    private Media resolve(UUID uuid, String name, String slug) {
        CacheEntry cached = readCache(uuid);
        if (cached != null && fresh(cached)) {
            return new Media(cached.skinUrl, cached.capeUrl, cached.slim, null, null, null);
        }
        Media fetched = fetchMedia(uuid, name, slug);
        Media merged = merge(uuid, fetched);
        if (merged.hasAnything()) {
            saveCache(uuid, merged);
            return merged;
        }
        if (cached != null) {
            return new Media(cached.skinUrl, cached.capeUrl, cached.slim, null, null, null);
        }
        Media fallback = new Media(fallbackSkin.startsWith("http") ? fallbackSkin : null,
                fallbackCape.startsWith("http") ? fallbackCape : null, false, null, null, null);
        return fallback.hasAnything() ? fallback : null;
    }

    private Media fetchMedia(UUID uuid, String name, String slug) {
        try {
            Media skin = fetch(endpoints.skin(uuid.toString(), slug, name));
            if (!capeEnabled) {
                return skin;
            }
            Media cape = fetch(endpoints.cape(uuid.toString(), slug, name));
            return new Media(skin.skinUrl(), cape.capeUrl(), skin.slim(), skin.skinBytes(), cape.capeBytes(),
                    skin.contentType);
        } catch (RuntimeException e) {
            LOG.debug("Skin media request failed: {}", e.getClass().getSimpleName());
            return Media.empty();
        }
    }

    private Media fetch(URI uri) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Accept", "application/json, image/png, image/jpeg");
        String bearer = tokens.gameSessionToken() != null && !tokens.gameSessionToken().isBlank()
                ? tokens.gameSessionToken() : tokens.accessToken();
        if (bearer != null && !bearer.isBlank()) {
            headers.put("Authorization", "Bearer " + bearer);
        }
        if (tokens.hwid() != null && !tokens.hwid().isBlank()) {
            headers.put("X-HWID", tokens.hwid());
        }
        Http.Response response = http.send(Http.Request.get(uri, headers, Duration.ofSeconds(20))).join();
        if (response.status() != 200 || response.body() == null || response.body().length == 0) {
            return Media.empty();
        }
        String contentType = response.header("Content-Type");
        if (contentType != null && contentType.toLowerCase(Locale.ROOT).startsWith("image/")) {
            return new Media(null, null, false, response.body(), null, contentType);
        }
        return parseJsonMedia(new String(response.body(), StandardCharsets.UTF_8));
    }

    private Media parseJsonMedia(String body) {
        try {
            JsonElement element = JsonParser.parseString(body);
            if (!element.isJsonObject()) {
                return Media.empty();
            }
            JsonObject object = element.getAsJsonObject();
            String value = Json.optString(object, "value", null);
            if (value == null) {
                value = Json.optString(object, "texturesValue", null);
            }
            if (value != null && !value.isBlank()) {
                try {
                    String decoded = new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8);
                    JsonObject decodedObject = JsonParser.parseString(decoded).getAsJsonObject();
                    Media fromTextures = parseTextures(decodedObject);
                    if (fromTextures.hasAnything()) {
                        return fromTextures;
                    }
                } catch (RuntimeException ignored) {
                }
            }
            JsonObject textures = object.has("textures") && object.get("textures").isJsonObject()
                    ? object.getAsJsonObject("textures") : null;
            if (textures != null) {
                Media fromTextures = parseTextures(object);
                if (fromTextures.hasAnything()) {
                    return fromTextures;
                }
            }
            String skinUrl = firstUrl(object, "skinUrl");
            if (skinUrl == null && object.has("skin") && object.get("skin").isJsonObject()) {
                skinUrl = firstUrl(object.getAsJsonObject("skin"), "url");
            }
            String capeUrl = firstUrl(object, "capeUrl");
            if (capeUrl == null && object.has("cape") && object.get("cape").isJsonObject()) {
                capeUrl = firstUrl(object.getAsJsonObject("cape"), "url");
            }
            String model = Json.optString(object, "skinModel", Json.optString(object, "model", ""));
            boolean slim = model.equalsIgnoreCase("slim") || model.equalsIgnoreCase("alex");
            return new Media(resolveUrl(skinUrl), resolveUrl(capeUrl), slim, null, null, null);
        } catch (RuntimeException e) {
            return Media.empty();
        }
    }

    private Media parseTextures(JsonObject root) {
        JsonObject textures = root.has("textures") && root.get("textures").isJsonObject()
                ? root.getAsJsonObject("textures") : null;
        if (textures == null) {
            return Media.empty();
        }
        String skinUrl = null;
        String capeUrl = null;
        boolean slim = false;
        if (textures.has("SKIN") && textures.get("SKIN").isJsonObject()) {
            JsonObject skin = textures.getAsJsonObject("SKIN");
            skinUrl = firstUrl(skin, "url");
            if (skin.has("metadata") && skin.get("metadata").isJsonObject()) {
                String model = Json.optString(skin.getAsJsonObject("metadata"), "model", "");
                slim = model.equalsIgnoreCase("slim") || model.equalsIgnoreCase("alex");
            }
        }
        if (textures.has("CAPE") && textures.get("CAPE").isJsonObject()) {
            capeUrl = firstUrl(textures.getAsJsonObject("CAPE"), "url");
        }
        return new Media(resolveUrl(skinUrl), resolveUrl(capeUrl), slim, null, null, null);
    }

    private Media merge(UUID uuid, Media fetched) {
        if (fetched == null) {
            return Media.empty();
        }
        String skinUrl = fetched.skinUrl();
        String capeUrl = fetched.capeUrl();
        byte[] skinBytes = fetched.skinBytes();
        byte[] capeBytes = fetched.capeBytes();
        if (skinBytes != null) {
            try {
                String name = "skin-" + uuid + ".png";
                writeImage(name, skinBytes);
                skinUrl = localUrl(name);
            } catch (IOException ignored) {
            }
        }
        if (capeBytes != null) {
            try {
                String name = "cape-" + uuid + ".png";
                writeImage(name, capeBytes);
                capeUrl = localUrl(name);
            } catch (IOException ignored) {
            }
        }
        return new Media(skinUrl, capeUrl, fetched.slim(), skinBytes, capeBytes, fetched.contentType());
    }

    private void writeImage(String name, byte[] bytes) throws IOException {
        IO.atomicWrite(cacheDir.resolve(IO.safeFileName(name)), bytes);
    }

    private static boolean hasTextures(JsonObject profile) {
        if (!profile.has("properties") || !profile.get("properties").isJsonArray()) {
            return false;
        }
        for (JsonElement element : profile.getAsJsonArray("properties")) {
            if (element.isJsonObject() && "textures".equals(Json.optString(element.getAsJsonObject(), "name", ""))) {
                return true;
            }
        }
        return false;
    }

    private CacheEntry readCache(UUID uuid) {
        Path file = cacheDir.resolve("cache-" + uuid + ".json");
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            return Json.fromJson(Files.readString(file), CacheEntry.class);
        } catch (Exception e) {
            return null;
        }
    }

    private void saveCache(UUID uuid, Media media) {
        try {
            CacheEntry entry = new CacheEntry();
            entry.fetchedAt = TimeFormat.nowIso();
            entry.skinUrl = media.skinUrl();
            entry.capeUrl = media.capeUrl();
            entry.slim = media.slim();
            IO.atomicWriteString(cacheDir.resolve("cache-" + uuid + ".json"), Json.PRETTY.toJson(entry));
        } catch (IOException ignored) {
        }
    }

    private boolean fresh(CacheEntry entry) {
        Instant fetched = TimeFormat.parseInstant(entry.fetchedAt);
        return fetched != null && fetched.plus(Duration.ofMinutes(ttlMinutes)).isAfter(Instant.now());
    }

    private String localUrl(String name) {
        String base = skinBaseUrl();
        return base == null ? null : base + "/gmlgetout/skin/" + name;
    }

    private static String skinBaseUrl() {
        String configured = System.getProperty("gmlgetout.authlib.skinBase");
        if (configured != null && !configured.isBlank()) {
            return configured.replaceAll("/+$", "");
        }
        String forwarder = System.getProperty("gmlgetout.authlib.forwarder");
        if (forwarder != null && !forwarder.isBlank()) {
            return forwarder.replaceAll("/+$", "");
        }
        String base = BridgeState.baseUrl();
        return base == null ? null : base.replaceAll("/+$", "");
    }

    private static String resolveUrl(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            return trimmed;
        }
        String base = skinBaseUrl();
        if (base == null) {
            return trimmed;
        }
        return base + (trimmed.startsWith("/") ? trimmed : "/" + trimmed);
    }

    private static String allowedUrl(String value) {
        if (value == null) {
            return null;
        }
        return value.startsWith("http://") || value.startsWith("https://") ? value : null;
    }

    private static String firstUrl(JsonObject object, String key) {
        JsonElement element = object.get(key);
        if (element == null || !element.isJsonPrimitive()) {
            return null;
        }
        String value = element.getAsString();
        return value.isBlank() ? null : value;
    }

    public void serve(HttpExchange exchange, String name) throws IOException {
        String sanitized = IO.safeFileName(name);
        if (!sanitized.equals(name) || sanitized.contains("..")) {
            Exchange.writeEmpty(exchange, 404);
            return;
        }
        Path file = cacheDir.resolve(sanitized);
        if (!Files.isRegularFile(file) || !PathSafetyLocal.inside(cacheDir, file)) {
            Exchange.writeEmpty(exchange, 404);
            return;
        }
        byte[] bytes = Files.readAllBytes(file);
        String contentType = sanitized.endsWith(".png") ? "image/png" : "application/octet-stream";
        Exchange.writeBytes(exchange, 200, contentType, bytes);
    }

    public List<String> skinDomains() {
        Set<String> domains = new LinkedHashSet<>(List.of("127.0.0.1", "localhost"));
        domains.addAll(configuredDomains);
        addHost(domains, endpoints.baseUrl());
        addHost(domains, fallbackSkin);
        addHost(domains, fallbackCape);
        return new ArrayList<>(domains);
    }

    private static void addHost(Set<String> domains, String url) {
        if (url == null || !url.startsWith("http")) {
            return;
        }
        try {
            String host = URI.create(url).getHost();
            if (host != null && !host.isBlank()) {
                domains.add(host);
            }
        } catch (RuntimeException ignored) {
        }
    }

    private static final class PathSafetyLocal {
        static boolean inside(Path root, Path candidate) {
            return candidate.toAbsolutePath().normalize().startsWith(root.toAbsolutePath().normalize());
        }
    }
}
