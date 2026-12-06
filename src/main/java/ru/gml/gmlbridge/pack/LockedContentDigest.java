package ru.gml.gmlbridge.pack;

import ru.gml.gmlbridge.api.GmlModels;
import ru.gml.gmlbridge.util.HashVerifier;

import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.List;

/**
 * Exact canonical locked-content digest used by the official GML/Inspirato launcher.
 *
 * <pre>
 * BLAKE3(JSON{
 *   cleanupProtection: {
 *     exactFiles: sorted case-insensitively then ordinally,
 *     recursiveDirectories: sorted case-insensitively then ordinally
 *   },
 *   files: [
 *     { hash, hashAlgorithm, optionalId?, path, policy, resetRevision?, scopeId, size, sourceId? }
 *   ] sorted by path ordinally
 * })
 * </pre>
 *
 * JSON object keys are emitted in ordinal order; null properties are omitted; there is no whitespace.
 * Files are the signed platform variant projection (selectedFilePaths for the current platform), not every
 * file in the aggregate manifest.
 */
public final class LockedContentDigest {
    private static final Comparator<String> CASE_INSENSITIVE_THEN_ORDINAL =
            String.CASE_INSENSITIVE_ORDER.thenComparing(Comparator.naturalOrder());

    private LockedContentDigest() {
    }

    public static String compute(ManifestView view) {
        return compute(view.manifest(), view.platformFiles());
    }

    public static String compute(GmlModels.ManifestPayload manifest) {
        return compute(manifest, manifest.files == null ? List.of() : manifest.files);
    }

    public static String canonicalJson(GmlModels.ManifestPayload manifest) {
        return canonicalJson(manifest, manifest.files == null ? List.of() : manifest.files);
    }

    public static String compute(GmlModels.ManifestPayload manifest, List<GmlModels.ManifestFile> files) {
        return HashVerifier.blake3().hex(canonicalJson(manifest, files).getBytes(StandardCharsets.UTF_8));
    }

    public static String canonicalJson(GmlModels.ManifestPayload manifest, List<GmlModels.ManifestFile> files) {
        StringBuilder json = new StringBuilder(1_700_000);
        json.append('{');

        // Canonical writer sorts object keys ordinally: cleanupProtection before files.
        json.append("\"cleanupProtection\":{");
        json.append("\"exactFiles\":");
        appendStringArray(json, sorted(manifest.cleanupProtection == null
                ? null : manifest.cleanupProtection.exactFiles));
        json.append(",\"recursiveDirectories\":");
        appendStringArray(json, sorted(manifest.cleanupProtection == null
                ? null : manifest.cleanupProtection.recursiveDirectories));
        json.append("},");

        json.append("\"files\":[");
        boolean first = true;
        if (files != null) {
            List<GmlModels.ManifestFile> ordered = files.stream()
                    .filter(file -> file != null && file.path != null)
                    .sorted(Comparator.comparing(file -> file.path))
                    .toList();
            for (GmlModels.ManifestFile file : ordered) {
                if (!first) {
                    json.append(',');
                }
                first = false;
                appendFile(json, file);
            }
        }
        json.append("]}");
        return json.toString();
    }

    private static void appendFile(StringBuilder json, GmlModels.ManifestFile file) {
        json.append('{');
        boolean first = true;
        first = appendStringField(json, "hash", file.hash, first);
        first = appendStringField(json, "hashAlgorithm", file.hashAlgorithm, first);
        first = appendStringField(json, "optionalId", file.optionalId, first);
        first = appendStringField(json, "path", file.path, first);
        first = appendStringField(json, "policy", file.policy, first);
        if (file.resetRevision != null) {
            if (!first) {
                json.append(',');
            }
            json.append("\"resetRevision\":").append(file.resetRevision);
            first = false;
        }
        first = appendStringField(json, "scopeId", file.scopeId, first);
        if (!first) {
            json.append(',');
        }
        json.append("\"size\":").append(file.size);
        first = false;
        appendStringField(json, "sourceId", file.sourceId, first);
        json.append('}');
    }

    private static boolean appendStringField(StringBuilder json, String key, String value, boolean first) {
        if (value == null) {
            return first;
        }
        if (!first) {
            json.append(',');
        }
        json.append('"').append(key).append("\":");
        appendCanonicalString(json, value);
        return false;
    }

    private static void appendStringArray(StringBuilder json, List<String> values) {
        json.append('[');
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                json.append(',');
            }
            appendCanonicalString(json, values.get(i));
        }
        json.append(']');
    }

    /**
     * Matches System.Text.Json's default JavaScriptEncoder used by the official launcher:
     * non-ASCII, '+', '&', '<', '>', quote and control characters are emitted as uppercase unicode escapes;
     * JSON quote/backslash are the normal short escapes.
     */
    private static void appendCanonicalString(StringBuilder json, String value) {
        json.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> json.append("\\\"");
                case '\\' -> json.append("\\\\");
                case '\b' -> json.append("\\b");
                case '\f' -> json.append("\\f");
                case '\n' -> json.append("\\n");
                case '\r' -> json.append("\\r");
                case '\t' -> json.append("\\t");
                case '+' -> json.append("\\u002B");
                case '&' -> json.append("\\u0026");
                case '\'' -> json.append("\\u0027");
                case '<' -> json.append("\\u003C");
                case '>' -> json.append("\\u003E");
                default -> {
                    if (c < 0x20 || c > 0x7E) {
                        json.append("\\u");
                        String hex = Integer.toHexString(c).toUpperCase(java.util.Locale.ROOT);
                        for (int pad = hex.length(); pad < 4; pad++) {
                            json.append('0');
                        }
                        json.append(hex);
                    } else {
                        json.append(c);
                    }
                }
            }
        }
        json.append('"');
    }

    private static List<String> sorted(List<String> values) {
        return values == null ? List.of() : values.stream()
                .filter(value -> value != null)
                .sorted(CASE_INSENSITIVE_THEN_ORDINAL)
                .toList();
    }
}
