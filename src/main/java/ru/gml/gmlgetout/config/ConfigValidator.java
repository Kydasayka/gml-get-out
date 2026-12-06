package ru.gml.gmlgetout.config;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

/** Validation shared by the config screen, import/export and runtime getters. */
public final class ConfigValidator {
    private ConfigValidator() {
    }

    public static boolean isHttpUrl(String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        try {
            URI uri = new URI(value.trim());
            String scheme = uri.getScheme();
            return ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                    && uri.getHost() != null && !uri.getHost().isBlank();
        } catch (URISyntaxException e) {
            return false;
        }
    }

    public static boolean isLoopbackHost(String value) {
        if (value == null) {
            return false;
        }
        String host = value.trim().toLowerCase(Locale.ROOT);
        return host.equals("127.0.0.1") || host.equals("localhost") || host.equals("::1") || host.equals("[::1]");
    }

    public static String sanitizeBaseUrl(String value, String fallback) {
        if (value == null) {
            return fallback;
        }
        String trimmed = value.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return isHttpUrl(trimmed) ? trimmed : fallback;
    }

    public static String sanitizePath(String value, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        String trimmed = value.trim();
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            return isHttpUrl(trimmed) ? trimmed : fallback;
        }
        return trimmed.startsWith("/") ? trimmed : "/" + trimmed;
    }

    public static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    public static boolean isOneOf(String value, String... allowed) {
        if (value == null) {
            return false;
        }
        for (String candidate : allowed) {
            if (candidate.equalsIgnoreCase(value)) {
                return true;
            }
        }
        return false;
    }
}
