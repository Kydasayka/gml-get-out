package ru.gml.gmlgetout.preset;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import ru.gml.gmlgetout.config.GmlBridgeConfig;
import ru.gml.gmlgetout.packet.PacketRules;
import ru.gml.gmlgetout.packet.PacketSigner;
import ru.gml.gmlgetout.util.Http;
import ru.gml.gmlgetout.util.IO;
import ru.gml.gmlgetout.util.Json;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Loads presets from three layers:
 * <ol>
 *   <li>built-in presets embedded in the jar (assets/gmlgetout/presets/index.json);</li>
 *   <li>cached remote presets downloaded from GitHub/raw JSON sources;</li>
 *   <li>user files in config/gmlgetout/presets/*.json (highest priority).</li>
 * </ol>
 * Remote sources are configured in config/gmlgetout/presets/sources.json and support relative index entries.
 */
public final class PresetStore {
    private static final String BUILTIN_ROOT = "/assets/gmlgetout/presets/";
    private static final String BUILTIN_INDEX = BUILTIN_ROOT + "index.json";
    private static final String BUILTIN_SOURCES = BUILTIN_ROOT + "sources.json";
    private static final int MAX_JSON_BYTES = 2 * 1024 * 1024;
    private static final Pattern GITHUB_BLOB = Pattern.compile(
            "^https?://github\\.com/([^/]+)/([^/]+)/(?:blob|raw)/([^/]+)/(.+)$",
            Pattern.CASE_INSENSITIVE);

    public record LoadResult(List<Preset> presets, List<String> errors) {
        public boolean empty() {
            return presets.isEmpty();
        }
    }

    public record Source(String id, String name, String url, boolean enabled, boolean autoUpdate,
                         int intervalMinutes) {
    }

    public record RefreshResult(int sourcesChecked, int presetsUpdated, List<String> errors) {
        public boolean success() {
            return errors.isEmpty();
        }
    }

    public record ActiveState(String id, String version, String sourceUrl, String appliedAt) {
        public static ActiveState empty() {
            return new ActiveState("", "", "", "");
        }

        public boolean valid() {
            return id != null && !id.isBlank();
        }
    }

    private record FetchResult(int status, String body, String etag, String lastModified) {
    }

    private record PresetRef(String url, JsonObject inline, String id) {
    }

    private final Path presetsDir;
    private final Path remoteDir;
    private final Path indicesDir;
    private final Path sourcesFile;
    private final Path stateFile;
    private final Path activeFile;

    public PresetStore(Path presetsDir) {
        this.presetsDir = presetsDir.toAbsolutePath().normalize();
        this.remoteDir = this.presetsDir.resolve("remote");
        this.indicesDir = this.presetsDir.resolve("indices");
        this.sourcesFile = this.presetsDir.resolve("sources.json");
        this.stateFile = this.presetsDir.resolve("update-state.json");
        this.activeFile = this.presetsDir.resolve("active.json");
    }

    public static PresetStore fromConfig() {
        return new PresetStore(GmlBridgeConfig.presetsDir());
    }

    public Path presetsDir() {
        return presetsDir;
    }

    public Path remoteDir() {
        return remoteDir;
    }

    public Path sourcesFile() {
        return sourcesFile;
    }

    // ------------------------------------------------------------------ local load

    public LoadResult loadAll(boolean includeBuiltin) {
        List<String> errors = new ArrayList<>();
        Map<String, Preset> byId = new LinkedHashMap<>();
        if (includeBuiltin) {
            loadBuiltin(byId, errors);
        }
        loadRemote(byId, errors);
        loadLocal(byId, errors);
        List<Preset> presets = new ArrayList<>(byId.values());
        presets.sort(Comparator
                .comparing((Preset p) -> p.builtin() ? 0 : p.remote() ? 2 : 1)
                .thenComparing(Preset::displayName, String.CASE_INSENSITIVE_ORDER));
        return new LoadResult(List.copyOf(presets), List.copyOf(errors));
    }

    private void loadBuiltin(Map<String, Preset> byId, List<String> errors) {
        try {
            String text = resourceText(BUILTIN_INDEX);
            if (text == null) {
                return;
            }
            JsonElement root = JsonParser.parseString(text);
            List<JsonElement> entries = new ArrayList<>();
            if (root.isJsonArray()) {
                root.getAsJsonArray().forEach(entries::add);
            } else if (root.isJsonObject()) {
                JsonObject object = root.getAsJsonObject();
                JsonElement presets = object.get("presets");
                if (presets != null && presets.isJsonArray()) {
                    presets.getAsJsonArray().forEach(entries::add);
                } else if (object.has("id") && (object.has("values") || object.has("config"))) {
                    entries.add(object);
                }
            }
            for (JsonElement entry : entries) {
                try {
                    if (entry.isJsonPrimitive()) {
                        String file = entry.getAsString();
                        String presetText = resourceText(BUILTIN_ROOT + stripLeadingSlash(file));
                        if (presetText == null) {
                            errors.add("Built-in preset not found: " + file);
                            continue;
                        }
                        Preset preset = Preset.parse(Json.object(presetText), file, true, false,
                                "built-in", "", null);
                        byId.put(preset.id(), preset);
                    } else if (entry.isJsonObject()) {
                        JsonObject object = entry.getAsJsonObject();
                        String file = object.has("file") ? object.get("file").getAsString() : "";
                        if (!file.isBlank()) {
                            String presetText = resourceText(BUILTIN_ROOT + stripLeadingSlash(file));
                            if (presetText == null) {
                                errors.add("Built-in preset not found: " + file);
                                continue;
                            }
                            Preset preset = Preset.parse(Json.object(presetText), file, true, false,
                                    "built-in", "", null);
                            byId.put(preset.id(), preset);
                        } else if (object.has("values") || object.has("config")) {
                            Preset preset = Preset.parse(object, "builtin", true, false,
                                    "built-in", "", null);
                            byId.put(preset.id(), preset);
                        }
                    }
                } catch (RuntimeException e) {
                    errors.add("Unable to load a built-in preset: " + e.getMessage());
                }
            }
        } catch (RuntimeException e) {
            errors.add("Unable to read built-in preset index: " + e.getMessage());
        }
    }

    private void loadLocal(Map<String, Preset> byId, List<String> errors) {
        if (!Files.isDirectory(presetsDir)) {
            return;
        }
        try (Stream<Path> stream = Files.list(presetsDir)) {
            List<Path> files = stream
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json"))
                    .filter(path -> !isReservedFile(path.getFileName().toString()))
                    .sorted()
                    .toList();
            for (Path file : files) {
                try {
                    Preset preset = Preset.load(file, false, false, "local");
                    byId.put(preset.id(), preset);
                } catch (Exception e) {
                    errors.add(file.getFileName() + ": " + e.getMessage());
                }
            }
        } catch (IOException e) {
            errors.add("Unable to scan the preset folder: " + e.getMessage());
        }
    }

    private void loadRemote(Map<String, Preset> byId, List<String> errors) {
        if (!Files.isDirectory(remoteDir)) {
            return;
        }
        try (Stream<Path> stream = Files.list(remoteDir)) {
            List<Path> files = stream
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json"))
                    .sorted()
                    .toList();
            for (Path file : files) {
                try {
                    JsonObject root = Json.object(IO.readString(file, MAX_JSON_BYTES));
                    Preset preset = Preset.parse(root, file.getFileName().toString(), false, true,
                            Json.optString(root, "_sourceLabel", "remote"), Json.optString(root, "_sourceUrl", ""),
                            file);
                    byId.put(preset.id(), preset);
                } catch (Exception e) {
                    errors.add(file.getFileName() + ": " + e.getMessage());
                }
            }
        } catch (IOException e) {
            errors.add("Unable to scan the remote preset cache: " + e.getMessage());
        }
    }

    private static boolean isReservedFile(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.equals("sources.json") || lower.equals("active.json")
                || lower.equals("update-state.json") || lower.startsWith(".");
    }

    // ------------------------------------------------------------------ sources

    public void ensureDefaults() {
        try {
            IO.ensureDirectory(presetsDir);
            IO.ensureDirectory(remoteDir);
            IO.ensureDirectory(indicesDir);
            if (!Files.isRegularFile(sourcesFile)) {
                String bundled = resourceText(BUILTIN_SOURCES);
                if (bundled != null) {
                    IO.atomicWriteString(sourcesFile, bundled);
                } else {
                    IO.atomicWriteString(sourcesFile, Json.PRETTY.toJson(defaultSourcesJson()));
                }
            }
        } catch (IOException e) {
            // A read-only game directory is possible; callers report the error when they try to refresh.
        }
    }

    public List<Source> readSources() {
        ensureDefaults();
        if (!Files.isRegularFile(sourcesFile)) {
            return List.of();
        }
        try {
            JsonObject root = Json.object(IO.readString(sourcesFile, MAX_JSON_BYTES));
            JsonArray array = root.get("sources") != null && root.get("sources").isJsonArray()
                    ? root.getAsJsonArray("sources")
                    : root.get("presets") != null && root.get("presets").isJsonArray()
                    ? root.getAsJsonArray("presets") : new JsonArray();
            List<Source> result = new ArrayList<>();
            for (JsonElement element : array) {
                if (element == null || !element.isJsonObject()) {
                    continue;
                }
                JsonObject object = element.getAsJsonObject();
                String url = normalizeUrl(Json.optString(object, "url", ""));
                if (url.isBlank()) {
                    continue;
                }
                String id = Preset.sanitizeId(Json.optString(object, "id", "src-" + shortHash(url)));
                String name = Json.optString(object, "name", id);
                boolean enabled = Json.optBoolean(object, "enabled", true);
                boolean autoUpdate = Json.optBoolean(object, "autoUpdate", true);
                int defaultInterval = 360;
                try {
                    defaultInterval = GmlBridgeConfig.PRESETS_UPDATE_INTERVAL_MINUTES.get();
                } catch (LinkageError | RuntimeException ignored) {
                    // Unit tests and very early startup may not have NeoForge configs on the classpath.
                }
                int interval = (int) Math.max(5, Json.optLong(object, "intervalMinutes", defaultInterval));
                result.add(new Source(id, name, url, enabled, autoUpdate, interval));
            }
            return List.copyOf(result);
        } catch (RuntimeException | IOException e) {
            return List.of();
        }
    }

    public Source addSource(String url, String name) {
        String normalized = normalizeUrl(url);
        if (normalized.isBlank()) {
            throw new IllegalArgumentException("Enter a valid http(s) URL to a preset or index JSON");
        }
        List<Source> sources = new ArrayList<>(readSources());
        String id = "src-" + shortHash(normalized);
        Source source = new Source(id, name == null || name.isBlank() ? hostOf(normalized) : name.trim(),
                normalized, true, true, GmlBridgeConfig.PRESETS_UPDATE_INTERVAL_MINUTES.get());
        sources.removeIf(existing -> existing.id().equals(id) || existing.url().equalsIgnoreCase(normalized));
        sources.add(source);
        writeSources(sources);
        return source;
    }

    public void removeSource(String id) {
        List<Source> sources = new ArrayList<>(readSources());
        sources.removeIf(source -> source.id().equals(id));
        writeSources(sources);
    }

    private void writeSources(List<Source> sources) {
        try {
            IO.ensureDirectory(presetsDir);
            JsonObject root = defaultSourcesJson();
            JsonArray array = new JsonArray();
            for (Source source : sources) {
                JsonObject object = new JsonObject();
                object.addProperty("id", source.id());
                object.addProperty("name", source.name());
                object.addProperty("url", source.url());
                object.addProperty("enabled", source.enabled());
                object.addProperty("autoUpdate", source.autoUpdate());
                object.addProperty("intervalMinutes", source.intervalMinutes());
                array.add(object);
            }
            root.add("sources", array);
            IO.atomicWriteString(sourcesFile, Json.PRETTY.toJson(root));
        } catch (IOException e) {
            throw new IllegalStateException("Unable to save preset sources: " + e.getMessage(), e);
        }
    }

    private static JsonObject defaultSourcesJson() {
        JsonObject root = new JsonObject();
        root.addProperty("schemaVersion", 1);
        root.addProperty("_readme",
                "Add GitHub raw index.json / preset.json URLs here. Relative URLs inside an index are resolved "
                        + "against the index URL. Set enabled=false to keep a source without checking it.");
        root.add("sources", new JsonArray());
        return root;
    }

    // ------------------------------------------------------------------ remote refresh

    /**
     * Downloads enabled sources. Manual refresh checks every enabled source; automatic refresh checks only sources
     * whose autoUpdate flag is true and whose interval has elapsed.
     */
    public synchronized RefreshResult refresh(Http http, boolean manual) {
        ensureDefaults();
        List<String> errors = new ArrayList<>();
        if (http == null) {
            return new RefreshResult(0, 0, List.of("HTTP client is not ready"));
        }
        List<Source> sources = readSources();
        JsonObject state = readState();
        JsonObject entries = state.get("entries") != null && state.get("entries").isJsonObject()
                ? state.getAsJsonObject("entries") : new JsonObject();
        int checked = 0;
        int updated = 0;
        Set<String> seen = new LinkedHashSet<>();
        for (Source source : sources) {
            if (!source.enabled()) {
                continue;
            }
            if (!manual && (!source.autoUpdate() || !isDue(entries, "source:" + source.id(),
                    source.intervalMinutes()))) {
                continue;
            }
            checked++;
            try {
                JsonObject sourceState = stateObject(entries, "source:" + source.id());
                String etag = Json.optString(sourceState, "etag", "");
                String modified = Json.optString(sourceState, "lastModified", "");
                FetchResult index = fetch(http, source.url(), etag, modified);
                sourceState.addProperty("lastChecked", System.currentTimeMillis());
                String indexBody;
                boolean freshIndex = false;
                String freshEtag = null;
                String freshModified = null;
                if (index.status() == 304) {
                    indexBody = readCachedIndex(source.id());
                    if (indexBody.isBlank()) {
                        errors.add(source.name() + ": HTTP 304 but the cached index is missing; remove "
                                + "update-state.json and retry");
                        continue;
                    }
                } else if (index.status() != 200) {
                    errors.add(source.name() + ": HTTP " + index.status());
                    continue;
                } else {
                    indexBody = index.body();
                    freshIndex = true;
                    freshEtag = index.etag();
                    freshModified = index.lastModified();
                }
                JsonElement rootElement;
                try {
                    rootElement = JsonParser.parseString(indexBody);
                } catch (RuntimeException e) {
                    errors.add(source.name() + ": invalid JSON");
                    continue;
                }
                if (freshIndex) {
                    if (writeCachedIndex(source.id(), indexBody)) {
                        if (freshEtag != null) {
                            sourceState.addProperty("etag", freshEtag);
                        }
                        if (freshModified != null) {
                            sourceState.addProperty("lastModified", freshModified);
                        }
                    } else {
                        errors.add(source.name() + ": unable to cache the index; auto-update may re-download it");
                        sourceState.remove("etag");
                        sourceState.remove("lastModified");
                    }
                }
                List<PresetRef> refs = presetRefs(rootElement, source.url());
                if (refs.isEmpty()) {
                    errors.add(source.name() + ": no presets or preset URLs found");
                    continue;
                }
                if (refs.size() > 200) {
                    errors.add(source.name() + ": index lists more than 200 presets; only the first 200 are used");
                    refs = refs.subList(0, 200);
                }
                for (PresetRef ref : refs) {
                    try {
                        if (ref.inline() != null) {
                            updated += saveRemotePreset(source, ref.url(), ref.inline(), ref.id(), entries, errors);
                        } else if (ref.url() != null && !ref.url().isBlank() && seen.add(ref.url())) {
                            updated += fetchAndSavePreset(http, source, ref, entries, errors);
                        }
                    } catch (RuntimeException e) {
                        errors.add(source.name() + ": " + e.getMessage());
                    }
                }
            } catch (RuntimeException e) {
                errors.add(source.name() + ": " + e.getMessage());
            }
        }
        if (checked > 0) {
            state.add("entries", entries);
            writeState(state);
        }
        return new RefreshResult(checked, updated, List.copyOf(errors));
    }

    private int fetchAndSavePreset(Http http, Source source, PresetRef ref, JsonObject entries,
                                    List<String> errors) {
        JsonObject urlState = stateObject(entries, "preset:" + ref.url());
        FetchResult response = fetch(http, ref.url(), Json.optString(urlState, "etag", ""),
                Json.optString(urlState, "lastModified", ""));
        if (response.status() == 304) {
            return 0;
        }
        if (response.status() != 200) {
            errors.add(source.name() + ": " + ref.url() + " -> HTTP " + response.status());
            return 0;
        }
        if (response.etag() != null) {
            urlState.addProperty("etag", response.etag());
        }
        if (response.lastModified() != null) {
            urlState.addProperty("lastModified", response.lastModified());
        }
        JsonObject root;
        try {
            root = Json.object(response.body());
        } catch (RuntimeException e) {
            errors.add(source.name() + ": " + ref.url() + " is not a JSON preset");
            return 0;
        }
        return saveRemotePreset(source, ref.url(), root, ref.id(), entries, errors);
    }

    private int saveRemotePreset(Source source, String url, JsonObject root, String fallbackId,
                                 JsonObject entries, List<String> errors) {
        String fallback = fallbackId == null || fallbackId.isBlank()
                ? fileStem(url) : fallbackId;
        Preset preset;
        try {
            preset = Preset.parse(root, fallback, false, true, source.name(), url, null);
        } catch (RuntimeException e) {
            errors.add(source.name() + ": preset " + fallback + ": " + e.getMessage());
            return 0;
        }
        if (preset.hasPackets()) {
            List<String> packetErrors = PacketRules.fromJson(preset.packets()).validate();
            if (!packetErrors.isEmpty()) {
                errors.add(source.name() + ": preset " + preset.id() + ": " + String.join("; ", packetErrors));
                return 0;
            }
        }
        try {
            IO.ensureDirectory(remoteDir);
            JsonObject stored = root.deepCopy();
            stored.addProperty("_sourceLabel", source.name());
            stored.addProperty("_sourceUrl", url);
            stored.addProperty("_fetchedAt", System.currentTimeMillis());
            Path target = remoteDir.resolve(IO.safeFileName(source.id() + "-" + preset.id()) + ".json");
            IO.atomicWriteString(target, Json.PRETTY.toJson(stored));
            return 1;
        } catch (IOException e) {
            errors.add(source.name() + ": unable to save preset " + preset.id() + ": " + e.getMessage());
            return 0;
        }
    }

    private static List<PresetRef> presetRefs(JsonElement rootElement, String sourceUrl) {
        List<PresetRef> result = new ArrayList<>();
        if (rootElement == null) {
            return result;
        }
        if (rootElement.isJsonObject()) {
            JsonObject root = rootElement.getAsJsonObject();
            if (root.get("presets") != null && root.get("presets").isJsonArray()) {
                for (JsonElement element : root.getAsJsonArray("presets")) {
                    addRef(result, element, sourceUrl);
                }
                return result;
            }
            if (root.get("presetUrls") != null && root.get("presetUrls").isJsonArray()) {
                for (JsonElement element : root.getAsJsonArray("presetUrls")) {
                    addRef(result, element, sourceUrl);
                }
                return result;
            }
            if (root.has("id") && (root.has("values") || root.has("config"))) {
                result.add(new PresetRef(sourceUrl, root, Json.optString(root, "id", "")));
            } else if (root.has("url")) {
                String url = resolve(sourceUrl, Json.optString(root, "url", ""));
                result.add(new PresetRef(url, null, Json.optString(root, "id", "")));
            }
        } else if (rootElement.isJsonArray()) {
            for (JsonElement element : rootElement.getAsJsonArray()) {
                addRef(result, element, sourceUrl);
            }
        }
        return result;
    }

    private static void addRef(List<PresetRef> result, JsonElement element, String sourceUrl) {
        if (element == null) {
            return;
        }
        if (element.isJsonPrimitive()) {
            result.add(new PresetRef(resolve(sourceUrl, element.getAsString()), null, ""));
            return;
        }
        if (!element.isJsonObject()) {
            return;
        }
        JsonObject object = element.getAsJsonObject();
        String url = Json.optString(object, "url", Json.optString(object, "file", ""));
        String id = Json.optString(object, "id", "");
        if (!url.isBlank()) {
            result.add(new PresetRef(resolve(sourceUrl, url), null, id));
        } else if (object.has("values") || object.has("config")) {
            result.add(new PresetRef("", object, id));
        }
    }

    private String readCachedIndex(String sourceId) {
        Path file = indicesDir.resolve(IO.safeFileName(sourceId) + ".json");
        if (!Files.isRegularFile(file)) {
            return "";
        }
        try {
            return IO.readString(file, MAX_JSON_BYTES);
        } catch (IOException e) {
            return "";
        }
    }

    private boolean writeCachedIndex(String sourceId, String body) {
        try {
            IO.ensureDirectory(indicesDir);
            IO.atomicWriteString(indicesDir.resolve(IO.safeFileName(sourceId) + ".json"), body);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private FetchResult fetch(Http http, String url, String etag, String lastModified) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Accept", "application/json");
        headers.put("User-Agent", "GMLGetOut-PresetUpdater/1.1");
        if (etag != null && !etag.isBlank()) {
            headers.put("If-None-Match", etag);
        }
        if (lastModified != null && !lastModified.isBlank()) {
            headers.put("If-Modified-Since", lastModified);
        }
        String currentUrl = url;
        for (int redirects = 0; redirects < 3; redirects++) {
            Http.Response response;
            try {
                response = http.send(new Http.Request("GET", URI.create(currentUrl), headers, null,
                        Duration.ofSeconds(20))).join();
            } catch (RuntimeException e) {
                Throwable cause = e.getCause() == null ? e : e.getCause();
                throw new IllegalStateException(cause.getMessage() == null
                        ? "network request failed" : cause.getMessage());
            }
            int status = response.status();
            if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                String location = response.header("Location");
                String next = resolve(currentUrl, location);
                if (next.isBlank()) {
                    return new FetchResult(status, "", null, null);
                }
                currentUrl = next;
                headers.remove("If-None-Match");
                headers.remove("If-Modified-Since");
                continue;
            }
            if (response.body() != null && response.body().length > MAX_JSON_BYTES) {
                throw new IllegalStateException("response is larger than 2 MiB");
            }
            return new FetchResult(status, response.bodyString(), response.header("ETag"),
                    response.header("Last-Modified"));
        }
        throw new IllegalStateException("too many redirects");
    }

    private boolean isDue(JsonObject entries, String key, int intervalMinutes) {
        JsonObject value = stateObject(entries, key);
        long lastChecked = Json.optLong(value, "lastChecked", 0L);
        if (lastChecked <= 0) {
            return true;
        }
        return System.currentTimeMillis() - lastChecked >= Math.max(5, intervalMinutes) * 60_000L;
    }

    private static JsonObject stateObject(JsonObject entries, String key) {
        JsonElement existing = entries.get(key);
        if (existing != null && existing.isJsonObject()) {
            return existing.getAsJsonObject();
        }
        JsonObject created = new JsonObject();
        entries.add(key, created);
        return created;
    }

    private JsonObject readState() {
        if (!Files.isRegularFile(stateFile)) {
            JsonObject root = new JsonObject();
            root.add("entries", new JsonObject());
            return root;
        }
        try {
            return Json.object(IO.readString(stateFile, MAX_JSON_BYTES));
        } catch (RuntimeException | IOException e) {
            JsonObject root = new JsonObject();
            root.add("entries", new JsonObject());
            return root;
        }
    }

    private void writeState(JsonObject state) {
        try {
            IO.ensureDirectory(presetsDir);
            IO.atomicWriteString(stateFile, Json.PRETTY.toJson(state));
        } catch (IOException ignored) {
        }
    }

    // ------------------------------------------------------------------ active preset

    public ActiveState readActive() {
        if (!Files.isRegularFile(activeFile)) {
            return ActiveState.empty();
        }
        try {
            JsonObject root = Json.object(IO.readString(activeFile, MAX_JSON_BYTES));
            return new ActiveState(Json.optString(root, "id", ""), Json.optString(root, "version", ""),
                    Json.optString(root, "sourceUrl", ""), Json.optString(root, "appliedAt", ""));
        } catch (RuntimeException | IOException e) {
            return ActiveState.empty();
        }
    }

    public void writeActive(Preset preset) {
        JsonObject root = new JsonObject();
        root.addProperty("id", preset.id());
        root.addProperty("version", preset.version());
        root.addProperty("sourceUrl", preset.sourceUrl());
        root.addProperty("appliedAt", Instant.now().toString());
        try {
            IO.ensureDirectory(presetsDir);
            IO.atomicWriteString(activeFile, Json.PRETTY.toJson(root));
        } catch (IOException ignored) {
        }
    }

    // ------------------------------------------------------------------ helpers

    public static String normalizeUrl(String raw) {
        if (raw == null) {
            return "";
        }
        String value = raw.trim();
        if (value.isEmpty()) {
            return "";
        }
        if (!value.contains("://")) {
            value = "https://" + value;
        }
        Matcher matcher = GITHUB_BLOB.matcher(value);
        if (matcher.matches()) {
            value = "https://raw.githubusercontent.com/" + matcher.group(1) + "/" + matcher.group(2)
                    + "/" + matcher.group(3) + "/" + matcher.group(4);
        }
        try {
            URI uri = URI.create(value);
            if (!"http".equalsIgnoreCase(uri.getScheme()) && !"https".equalsIgnoreCase(uri.getScheme())) {
                return "";
            }
            if (uri.getHost() == null || uri.getHost().isBlank()) {
                return "";
            }
            return uri.toString();
        } catch (RuntimeException e) {
            return "";
        }
    }

    private static String resolve(String base, String relative) {
        if (relative == null || relative.isBlank()) {
            return "";
        }
        try {
            URI uri = URI.create(relative);
            if (uri.isAbsolute()) {
                return normalizeUrl(relative);
            }
            return normalizeUrl(URI.create(base).resolve(relative).toString());
        } catch (RuntimeException e) {
            return "";
        }
    }

    private static String hostOf(String url) {
        try {
            return URI.create(url).getHost();
        } catch (RuntimeException e) {
            return "preset source";
        }
    }

    private static String shortHash(String value) {
        return PacketSigner.sha256Hex(value.getBytes(StandardCharsets.UTF_8)).substring(0, 12);
    }

    private static String fileStem(String url) {
        if (url == null) {
            return "preset";
        }
        try {
            String path = URI.create(url).getPath();
            if (path != null) {
                int slash = path.lastIndexOf('/');
                String name = slash >= 0 ? path.substring(slash + 1) : path;
                name = URLDecoder.decode(name, StandardCharsets.UTF_8);
                if (name.toLowerCase(Locale.ROOT).endsWith(".json")) {
                    name = name.substring(0, name.length() - 5);
                }
                if (!name.isBlank()) {
                    return name;
                }
            }
        } catch (RuntimeException ignored) {
        }
        return "preset";
    }

    private static String stripLeadingSlash(String value) {
        String result = value == null ? "" : value.trim();
        while (result.startsWith("/")) {
            result = result.substring(1);
        }
        return result;
    }

    private static String resourceText(String path) {
        try (InputStream input = PresetStore.class.getResourceAsStream(path)) {
            if (input == null) {
                return null;
            }
            return new String(IO.readAll(input, MAX_JSON_BYTES), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
    }
}
