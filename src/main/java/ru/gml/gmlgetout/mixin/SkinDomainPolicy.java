package ru.gml.gmlgetout.mixin;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Texture URL policy mirroring authlib-injector's skin-domain whitelist. The vanilla authlib only accepts
 * {@code .minecraft.net} and {@code .mojang.com}; GML and the local bridge need their own hosts. Domains are shared
 * with the Mixin class loader and the mod class loader through a system property.
 */
public final class SkinDomainPolicy {
    private static final String PROPERTY = "gmlgetout.authlib.skinDomains";
    private static final List<String> DEFAULT_ALLOWED = List.of(".minecraft.net", ".mojang.com");
    private static final List<String> BLOCKED = List.of(
            "bugs.mojang.com", "education.minecraft.net", "feedback.minecraft.net");
    private static final List<String> LOCAL = List.of("127.0.0.1", "localhost", "::1", "[::1]");

    private SkinDomainPolicy() {
    }

    /** Adds hosts or URLs to the shared allowlist. Never throws for bad input. */
    public static void addDomains(Iterable<String> values) {
        if (values == null) {
            return;
        }
        Set<String> merged = new LinkedHashSet<>(current());
        for (String value : values) {
            String normalized = normalize(value);
            if (normalized != null) {
                merged.add(normalized);
            }
        }
        System.setProperty(PROPERTY, String.join(",", merged));
    }

    /**
     * Returns {@code TRUE} or {@code FALSE} when the policy has an opinion, or {@code null} to let vanilla authlib
     * decide (which keeps the normal Mojang allow/block lists and URL validation).
     */
    public static Boolean check(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        URI uri;
        try {
            uri = new URI(url).normalize();
        } catch (URISyntaxException e) {
            return null;
        }
        String scheme = uri.getScheme();
        if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
            return null;
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            return null;
        }
        String normalized = host.toLowerCase(Locale.ROOT);
        if (isBlocked(normalized)) {
            return Boolean.FALSE;
        }
        if (isDefaultAllowed(normalized)) {
            return null;
        }
        if (LOCAL.contains(normalized)) {
            return Boolean.TRUE;
        }
        for (String pattern : current()) {
            if (matches(pattern, normalized)) {
                return Boolean.TRUE;
            }
        }
        return null;
    }

    public static Set<String> current() {
        Set<String> result = new LinkedHashSet<>();
        String value = System.getProperty(PROPERTY, "");
        for (String part : value.split(",")) {
            String normalized = normalize(part);
            if (normalized != null) {
                result.add(normalized);
            }
        }
        return result;
    }

    private static String normalize(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            try {
                String host = URI.create(trimmed).getHost();
                return host == null ? null : host.toLowerCase(Locale.ROOT);
            } catch (RuntimeException e) {
                return null;
            }
        }
        return trimmed.toLowerCase(Locale.ROOT);
    }

    private static boolean isDefaultAllowed(String host) {
        return matchesAny(DEFAULT_ALLOWED, host);
    }

    private static boolean isBlocked(String host) {
        return matchesAny(BLOCKED, host);
    }

    private static boolean matchesAny(List<String> patterns, String host) {
        for (String pattern : patterns) {
            if (matches(pattern, host)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matches(String pattern, String host) {
        if (pattern == null || pattern.isEmpty()) {
            return false;
        }
        if (pattern.startsWith(".")) {
            return host.endsWith(pattern);
        }
        return host.equals(pattern);
    }
}
