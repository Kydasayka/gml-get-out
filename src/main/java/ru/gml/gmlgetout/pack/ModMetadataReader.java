package ru.gml.gmlgetout.pack;

import com.google.gson.JsonObject;
import ru.gml.gmlgetout.util.Json;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Extracts a displayable name/version from NeoForge, Forge or Fabric mod jars without loading any code. */
public final class ModMetadataReader {
    public record ModInfo(String modId, String name, String version, String description) {
        public static ModInfo empty() {
            return new ModInfo("", "", "", "");
        }
    }

    private static final long MAX_METADATA_BYTES = 2L * 1024 * 1024;

    private ModMetadataReader() {
    }

    public static ModInfo read(java.nio.file.Path jar) {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            ZipEntry toml = zip.getEntry("META-INF/neoforge.mods.toml");
            if (toml == null) {
                toml = zip.getEntry("META-INF/mods.toml");
            }
            if (toml != null) {
                ModInfo info = parseToml(read(zip, toml));
                if (!info.name().isBlank() || !info.modId().isBlank()) {
                    return info;
                }
            }
            ZipEntry fabric = zip.getEntry("fabric.mod.json");
            if (fabric != null) {
                ModInfo info = parseFabric(read(zip, fabric));
                if (!info.name().isBlank() || !info.modId().isBlank()) {
                    return info;
                }
            }
            ZipEntry manifest = zip.getEntry("META-INF/MANIFEST.MF");
            if (manifest != null) {
                String text = read(zip, manifest);
                String title = manifestValue(text, "Implementation-Title");
                String version = manifestValue(text, "Implementation-Version");
                if (title != null || version != null) {
                    return new ModInfo("", title == null ? "" : title, version == null ? "" : version, "");
                }
            }
        } catch (Exception ignored) {
        }
        return ModInfo.empty();
    }

    private static String read(ZipFile zip, ZipEntry entry) throws IOException {
        if (entry.getSize() > MAX_METADATA_BYTES) {
            throw new IOException("Metadata is too large");
        }
        try (InputStream input = zip.getInputStream(entry)) {
            byte[] bytes = input.readNBytes((int) MAX_METADATA_BYTES + 1);
            return new String(bytes, StandardCharsets.UTF_8);
        }
    }

    private static ModInfo parseFabric(String text) {
        try {
            JsonObject object = Json.object(text);
            return new ModInfo(Json.optString(object, "id", ""), Json.optString(object, "name", ""),
                    Json.optString(object, "version", ""), Json.optString(object, "description", ""));
        } catch (RuntimeException e) {
            return ModInfo.empty();
        }
    }

    private static ModInfo parseToml(String text) {
        String block = firstModBlock(text);
        String modId = tomlValue(block, "modId");
        String version = tomlValue(block, "version");
        String displayName = tomlValue(block, "displayName");
        String description = tomlValue(block, "description");
        String name = displayName.isBlank() ? modId : displayName;
        return new ModInfo(modId, name, version, description);
    }

    private static String firstModBlock(String text) {
        int start = text.indexOf("[[mods]]");
        if (start < 0) {
            return text;
        }
        int next = text.indexOf("\n[[", start + 8);
        return next < 0 ? text.substring(start) : text.substring(start, next);
    }

    private static String tomlValue(String text, String key) {
        if (text == null) {
            return "";
        }
        java.util.regex.Pattern pattern = java.util.regex.Pattern.compile(
                "(?m)^\\s*" + java.util.regex.Pattern.quote(key) + "\\s*=\\s*(.+)$");
        java.util.regex.Matcher matcher = pattern.matcher(text);
        if (!matcher.find()) {
            return "";
        }
        String value = matcher.group(1).trim();
        if (value.startsWith("\"\"\"") || value.startsWith("'''")) {
            String delimiter = value.substring(0, 3);
            int end = text.indexOf(delimiter, matcher.end());
            if (end >= 0) {
                String raw = text.substring(matcher.end(), end);
                return cleanupMultiline(raw);
            }
        }
        if (value.startsWith("#")) {
            return "";
        }
        if (value.startsWith("\"")) {
            int end = value.indexOf('"', 1);
            return end > 0 ? value.substring(1, end) : value.substring(1);
        }
        if (value.startsWith("'")) {
            int end = value.indexOf('\'', 1);
            return end > 0 ? value.substring(1, end) : value.substring(1);
        }
        int comment = value.indexOf('#');
        return comment >= 0 ? value.substring(0, comment).trim() : value;
    }

    private static String cleanupMultiline(String value) {
        String cleaned = value.replace("\r", "");
        cleaned = cleaned.replaceAll("(?m)^\\s*", "");
        return cleaned.trim();
    }

    private static String manifestValue(String text, String key) {
        for (String line : text.replace("\r", "").split("\n")) {
            int colon = line.indexOf(':');
            if (colon > 0 && line.substring(0, colon).trim().equalsIgnoreCase(key)) {
                return line.substring(colon + 1).trim();
            }
        }
        return null;
    }

    public static String fallbackName(java.nio.file.Path file) {
        String name = file.getFileName().toString();
        if (name.toLowerCase(Locale.ROOT).endsWith(".disabled")) {
            name = name.substring(0, name.length() - ".disabled".length());
        }
        if (name.toLowerCase(Locale.ROOT).endsWith(".jar")) {
            name = name.substring(0, name.length() - 4);
        }
        return name;
    }
}
