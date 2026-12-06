package ru.gml.gmlgetout.preset;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import ru.gml.gmlgetout.util.IO;
import ru.gml.gmlgetout.util.Json;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * One installable configuration preset. A preset can carry ordinary config values, a complete packet rule set
 * (login body, headers, X-Client-Signature HMAC and response mapping), and optional auto-update metadata.
 */
public record Preset(
        int schemaVersion,
        String id,
        String name,
        String description,
        String version,
        String author,
        String homepage,
        List<String> tags,
        boolean reset,
        boolean autoUpdate,
        String sourceUrl,
        JsonObject values,
        JsonObject packets,
        boolean builtin,
        boolean remote,
        String sourceLabel,
        long fetchedAt,
        Path file
) {
    public static final int SCHEMA_VERSION = 1;

    public Preset {
        tags = tags == null ? List.of() : List.copyOf(tags);
        values = values == null ? new JsonObject() : values.deepCopy();
        packets = packets == null ? null : packets.deepCopy();
    }

    public boolean hasPackets() {
        return packets != null && !packets.isEmpty();
    }

    public String displayName() {
        String base = name == null || name.isBlank() ? id : name;
        return version == null || version.isBlank() ? base : base + "  ·  v" + version;
    }

    public String sourceText() {
        String label = sourceLabel == null || sourceLabel.isBlank() ? (builtin ? "built-in" : remote ? "remote" : "local")
                : sourceLabel;
        return remote ? "remote / " + label : label;
    }

    public static Preset parse(JsonObject root, String fallbackId, boolean builtin, boolean remote,
                               String sourceLabel, String sourceUrl, Path file) {
        if (root == null) {
            throw new IllegalArgumentException("Preset JSON must be an object");
        }
        int schema = (int) Json.optLong(root, "schemaVersion", SCHEMA_VERSION);
        if (schema > SCHEMA_VERSION) {
            throw new IllegalArgumentException("Preset schemaVersion " + schema + " is newer than supported "
                    + SCHEMA_VERSION);
        }
        String id = sanitizeId(Json.optString(root, "id", fallbackId));
        if (id.isBlank()) {
            throw new IllegalArgumentException("Preset id is empty");
        }
        String name = Json.optString(root, "name", id);
        String description = Json.optString(root, "description", "");
        String version = Json.optString(root, "version", "1");
        String author = Json.optString(root, "author", "");
        String homepage = Json.optString(root, "homepage", "");
        String presetSource = Json.optString(root, "sourceUrl", sourceUrl == null ? "" : sourceUrl);
        boolean autoUpdate = Json.optBoolean(root, "autoUpdate", !presetSource.isBlank());
        List<String> tags = stringList(root.get("tags"));
        JsonObject values = new JsonObject();
        if (root.has("values")) {
            if (!root.get("values").isJsonObject()) {
                throw new IllegalArgumentException("Preset values must be a JSON object");
            }
            values = root.getAsJsonObject("values");
        } else if (root.has("config")) {
            if (!root.get("config").isJsonObject()) {
                throw new IllegalArgumentException("Preset config must be a JSON object");
            }
            values = root.getAsJsonObject("config");
        }
        JsonObject packets = null;
        if (root.get("packets") != null) {
            if (!root.get("packets").isJsonObject()) {
                throw new IllegalArgumentException("Preset packets must be a JSON object");
            }
            packets = root.getAsJsonObject("packets");
        }
        if (values.isEmpty() && packets == null) {
            throw new IllegalArgumentException("Preset has no values or packets object");
        }
        boolean reset = Json.optBoolean(root, "reset", !values.isEmpty());
        String effectiveSource = Json.optString(root, "_sourceUrl", presetSource);
        String effectiveLabel = Json.optString(root, "_sourceLabel", sourceLabel);
        long fetchedAt = Json.optLong(root, "_fetchedAt", 0L);
        return new Preset(schema, id, name, description, version, author, homepage, tags, reset, autoUpdate,
                effectiveSource, values, packets, builtin, remote,
                effectiveLabel == null || effectiveLabel.isBlank() ? sourceLabel : effectiveLabel,
                fetchedAt, file);
    }

    public JsonObject toJson(boolean includeSecrets) {
        JsonObject root = new JsonObject();
        root.addProperty("schemaVersion", SCHEMA_VERSION);
        root.addProperty("id", id);
        root.addProperty("name", name);
        if (description != null && !description.isBlank()) {
            root.addProperty("description", description);
        }
        root.addProperty("version", version);
        if (author != null && !author.isBlank()) {
            root.addProperty("author", author);
        }
        if (homepage != null && !homepage.isBlank()) {
            root.addProperty("homepage", homepage);
        }
        if (!tags.isEmpty()) {
            JsonArray array = new JsonArray();
            tags.forEach(array::add);
            root.add("tags", array);
        }
        root.addProperty("reset", reset);
        root.addProperty("autoUpdate", autoUpdate);
        if (sourceUrl != null && !sourceUrl.isBlank()) {
            root.addProperty("sourceUrl", sourceUrl);
        }
        root.add("values", values.deepCopy());
        if (packets != null) {
            JsonObject exportedPackets = packets.deepCopy();
            if (!includeSecrets) {
                redactPackets(exportedPackets);
            }
            root.add("packets", exportedPackets);
        }
        return root;
    }

    public Path write(Path directory, boolean includeSecrets) throws IOException {
        IO.ensureDirectory(directory);
        Path target = directory.resolve(IO.safeFileName(id) + ".json");
        IO.atomicWriteString(target, Json.PRETTY.toJson(toJson(includeSecrets)));
        return target;
    }

    private static void redactPackets(JsonObject packets) {
        if (packets.get("signature") != null && packets.get("signature").isJsonObject()) {
            JsonObject signature = packets.getAsJsonObject("signature");
            if (signature.has("salt")) {
                signature.addProperty("salt", "");
            }
        }
    }

    private static List<String> stringList(com.google.gson.JsonElement element) {
        if (element == null || !element.isJsonArray()) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        for (com.google.gson.JsonElement item : element.getAsJsonArray()) {
            if (item != null && item.isJsonPrimitive()) {
                String value = item.getAsString();
                if (value != null && !value.isBlank()) {
                    result.add(value);
                }
            }
        }
        return List.copyOf(result);
    }

    public static String sanitizeId(String raw) {
        if (raw == null) {
            return "";
        }
        String value = raw.trim().toLowerCase(Locale.ROOT);
        value = value.replaceAll("[^a-z0-9._-]+", "-");
        value = value.replaceAll("^-+", "").replaceAll("-+$", "");
        return value.length() > 64 ? value.substring(0, 64) : value;
    }

    public static Preset load(Path file, boolean builtin, boolean remote, String sourceLabel) throws IOException {
        if (file == null || !Files.isRegularFile(file)) {
            throw new IOException("Preset file not found");
        }
        String text = IO.readString(file, 4L * 1024 * 1024);
        JsonObject root = Json.object(text);
        String fallback = file.getFileName() == null ? "preset" : file.getFileName().toString()
                .replaceFirst("(?i)\\.json$", "");
        return parse(root, fallback, builtin, remote, sourceLabel, "", file);
    }
}
