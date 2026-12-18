package ru.gml.gmlgetout.packet;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Set;

/**
 * Small, dependency-free implementation of the request signing primitives used by packet presets.
 * Supported algorithms are intentionally limited to digest/HMAC constructions that servers commonly use for
 * X-Client-Signature-style headers.
 */
public final class PacketSigner {
    public static final Set<String> ALGORITHMS = Set.of(
            "hmac-sha256", "hmac-sha1", "sha256", "sha1", "md5"
    );
    public static final Set<String> ENCODINGS = Set.of("hex", "base64", "base64url");
    public static final Set<String> TIMESTAMP_FORMATS = Set.of("unix_seconds", "unix_millis", "iso8601");

    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_INSTANT.withZone(ZoneOffset.UTC);

    private PacketSigner() {
    }

    public static String sign(String algorithm, String salt, String input) {
        return sign(algorithm, salt == null ? new byte[0] : salt.getBytes(StandardCharsets.UTF_8), input);
    }

    /** Signs using raw key bytes (for example a hex-decoded HMAC key). */
    public static String sign(String algorithm, byte[] key, String input) {
        String normalized = algorithm == null ? "hmac-sha256" : algorithm.trim().toLowerCase(Locale.ROOT);
        byte[] data = (input == null ? "" : input).getBytes(StandardCharsets.UTF_8);
        byte[] safeKey = key == null ? new byte[0] : key;
        try {
            return switch (normalized) {
                case "hmac-sha256" -> hmac("HmacSHA256", safeKey, data);
                case "hmac-sha1" -> hmac("HmacSHA1", safeKey, data);
                case "sha256" -> digest("SHA-256", data);
                case "sha1" -> digest("SHA-1", data);
                case "md5" -> digest("MD5", data);
                default -> throw new IllegalArgumentException("Unsupported signature algorithm: " + algorithm);
            };
        } catch (Exception e) {
            throw new IllegalStateException("Unable to compute the request signature", e);
        }
    }

    public static String signEncoded(String algorithm, String salt, String input, String encoding) {
        return signEncoded(algorithm, salt == null ? new byte[0] : salt.getBytes(StandardCharsets.UTF_8),
                input, encoding);
    }

    /** Returns bytes encoded according to hex, base64 or unpadded base64url. */
    public static String signEncoded(String algorithm, byte[] key, String input, String encoding) {
        String normalized = encoding == null ? "hex" : encoding.trim().toLowerCase(Locale.ROOT);
        String raw = sign(algorithm, key, input);
        return switch (normalized) {
            case "base64" -> Base64.getEncoder().encodeToString(HexFormat.of().parseHex(raw));
            case "base64url" -> Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(HexFormat.of().parseHex(raw));
            default -> raw;
        };
    }

    public static String sha256Hex(byte[] data) {
        try {
            return hex(MessageDigest.getInstance("SHA-256").digest(data == null ? new byte[0] : data));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }

    public static String timestamp(String format) {
        Instant now = Instant.now();
        String normalized = format == null ? "unix_millis" : format.trim().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "unix_seconds" -> String.valueOf(now.getEpochSecond());
            case "iso8601" -> ISO.format(now);
            default -> String.valueOf(now.toEpochMilli());
        };
    }

    public static String nonce() {
        // UUIDv4 simple (32 lowercase hex) matches the nonce format used by the Vestalis launcher.
        return java.util.UUID.randomUUID().toString().replace("-", "");
    }

    public static String randomUuid() {
        return java.util.UUID.randomUUID().toString();
    }

    public static String jsonEscape(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder builder = new StringBuilder(value.length() + 8);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> builder.append("\\\"");
                case '\\' -> builder.append("\\\\");
                case '\n' -> builder.append("\\n");
                case '\r' -> builder.append("\\r");
                case '\t' -> builder.append("\\t");
                case '\b' -> builder.append("\\b");
                case '\f' -> builder.append("\\f");
                default -> {
                    if (c < 0x20) {
                        builder.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    } else {
                        builder.append(c);
                    }
                }
            }
        }
        return builder.toString();
    }

    public static String normalizeNewlines(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\r\\n", "\r\n").replace("\\n", "\n").replace("\\r", "\r").replace("\\t", "\t");
    }

    private static String hmac(String algorithm, byte[] key, byte[] data) throws Exception {
        Mac mac = Mac.getInstance(algorithm);
        mac.init(new SecretKeySpec(key, algorithm));
        return hex(mac.doFinal(data));
    }

    private static String digest(String algorithm, byte[] data) throws Exception {
        return hex(MessageDigest.getInstance(algorithm).digest(data));
    }

    private static String hex(byte[] bytes) {
        return HexFormat.of().formatHex(bytes);
    }
}
