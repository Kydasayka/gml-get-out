package ru.gml.gmlgetout.config;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import ru.gml.gmlgetout.GmlBridgeMod;
import ru.gml.gmlgetout.util.IO;
import ru.gml.gmlgetout.util.Json;
import ru.gml.gmlgetout.util.TimeFormat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** JSON export/import for the whole client config. Secrets are excluded unless explicitly enabled. */
public final class ConfigIO {
    private ConfigIO() {
    }

    public record ImportResult(int applied, List<String> errors) {
        public boolean success() {
            return errors.isEmpty();
        }
    }

    public static JsonObject exportObject() {
        JsonObject root = new JsonObject();
        root.addProperty("schemaVersion", 1);
        root.addProperty("modVersion", GmlBridgeMod.VERSION);
        root.addProperty("exportedAt", TimeFormat.nowIso());
        root.add("values", valuesObject(GmlBridgeConfig.EXPORT_CONFIG_SECRETS.get()));
        return root;
    }

    /** Returns every config entry in the same flat shape used by JSON import and presets. */
    public static JsonObject valuesObject(boolean includeSecrets) {
        JsonObject values = new JsonObject();
        for (ConfigEntry entry : GmlBridgeConfig.entries()) {
            if (entry.secret() && !includeSecrets) {
                continue;
            }
            Object value = entry.get();
            if (value instanceof List<?> list) {
                JsonArray array = new JsonArray();
                for (Object item : list) {
                    array.add(String.valueOf(item));
                }
                values.add(entry.fullKey(), array);
            } else if (value instanceof Boolean bool) {
                values.addProperty(entry.fullKey(), bool);
            } else if (value instanceof Number number) {
                values.addProperty(entry.fullKey(), number);
            } else {
                values.addProperty(entry.fullKey(), value == null ? "" : String.valueOf(value));
            }
        }
        return values;
    }

    public static Path exportTo(Path target) throws IOException {
        Path path = target.toAbsolutePath().normalize();
        if (path.getFileName() == null || !path.getFileName().toString().toLowerCase().endsWith(".json")) {
            throw new IOException("Export path must end with .json");
        }
        IO.atomicWriteString(path, Json.PRETTY.toJson(exportObject()));
        return path;
    }

    public static ImportResult importFrom(Path source) throws IOException {
        Path path = source.toAbsolutePath().normalize();
        if (!Files.isRegularFile(path)) {
            return new ImportResult(0, List.of("File not found: " + path));
        }
        long size = Files.size(path);
        if (size > 4L * 1024 * 1024) {
            return new ImportResult(0, List.of("Config file is too large"));
        }
        String text = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
        JsonObject root = Json.object(text);
        JsonElement valuesElement = root.get("values");
        if (valuesElement == null || !valuesElement.isJsonObject()) {
            return new ImportResult(0, List.of("Missing values object"));
        }
        return applyValues(valuesElement.getAsJsonObject());
    }

    /**
     * Applies a flat map of config keys (section.key) to the live config, validates it, saves the TOML and mirrors the
     * early bootstrap file. Used by config import and by presets.
     */
    public static ImportResult applyValues(JsonObject values) {
        if (values == null) {
            return new ImportResult(0, List.of("Missing values object"));
        }
        List<String> errors = new ArrayList<>();
        int applied = 0;
        for (ConfigEntry entry : GmlBridgeConfig.entries()) {
            JsonElement element = values.get(entry.fullKey());
            if (element == null) {
                continue;
            }
            try {
                if (entry.kind() == ConfigEntry.Kind.LIST) {
                    if (!element.isJsonArray()) {
                        errors.add(entry.fullKey() + ": expected an array");
                        continue;
                    }
                    JsonArray array = element.getAsJsonArray();
                    List<String> list = new ArrayList<>();
                    for (JsonElement item : array) {
                        if (item.isJsonPrimitive()) {
                            list.add(item.getAsString());
                        }
                    }
                    entry.setRaw(list);
                } else if (entry.kind() == ConfigEntry.Kind.BOOLEAN) {
                    if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isBoolean()) {
                        errors.add(entry.fullKey() + ": expected a boolean");
                        continue;
                    }
                    entry.setBoolean(element.getAsBoolean());
                } else if (entry.kind() == ConfigEntry.Kind.INTEGER) {
                    if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
                        errors.add(entry.fullKey() + ": expected a number");
                        continue;
                    }
                    entry.setInteger(element.getAsInt());
                } else {
                    if (!element.isJsonPrimitive()) {
                        errors.add(entry.fullKey() + ": expected a string");
                        continue;
                    }
                    if (entry.secret() && element.getAsString().isBlank()) {
                        continue;
                    }
                    entry.setRaw(element.getAsString());
                }
                applied++;
            } catch (RuntimeException e) {
                errors.add(entry.fullKey() + ": " + e.getMessage());
            }
        }
        validateCritical(errors);
        try {
            GmlBridgeConfig.SPEC.save();
        } catch (RuntimeException e) {
            errors.add("Unable to save config: " + e.getMessage());
        }
        GmlBridgeConfig.writeBootstrap();
        return new ImportResult(applied, List.copyOf(errors));
    }

    private static void validateCritical(List<String> errors) {
        String baseUrl = GmlBridgeConfig.BASE_URL.get();
        if (baseUrl != null && !baseUrl.isBlank() && !ConfigValidator.isHttpUrl(baseUrl)) {
            errors.add("backend.baseUrl is not a valid http(s) URL");
        }
        if (!ConfigValidator.isHttpUrl(GmlBridgeConfig.AUTHLIB_UPSTREAM_URL.get())
                && !GmlBridgeConfig.AUTHLIB_UPSTREAM_URL.get().startsWith("{")) {
            errors.add("authlib.authlibUpstreamUrl must be an absolute URL or a {baseUrl} template");
        }
        if (GmlBridgeConfig.CONCURRENCY.get() < 1 || GmlBridgeConfig.CONCURRENCY.get() > 32) {
            errors.add("downloads.concurrency must be between 1 and 32");
        }
    }

    public static void resetAll() {
        for (ConfigEntry entry : GmlBridgeConfig.entries()) {
            entry.reset();
        }
        GmlBridgeConfig.SPEC.save();
        GmlBridgeConfig.writeBootstrap();
    }

    public static void resetSection(String section) {
        for (ConfigEntry entry : GmlBridgeConfig.entries(section)) {
            entry.reset();
        }
        GmlBridgeConfig.SPEC.save();
        GmlBridgeConfig.writeBootstrap();
    }

    public static String dumpForClipboard() {
        JsonObject export = exportObject();
        export.addProperty("secretsExcluded", !GmlBridgeConfig.EXPORT_CONFIG_SECRETS.get());
        return Json.PRETTY.toJson(export);
    }

    public static JsonPrimitive primitive(String value) {
        return new JsonPrimitive(value);
    }
}
