package ru.gml.gmlgetout.mixin;

/**
 * Bootstrap state readable before NeoForge and Minecraft classes are available. The authlib Mixin and the early
 * bridge server only touch this class and plain Java code.
 */
public final class BridgeState {
    private static volatile String baseUrl;
    private static volatile boolean earlyStarted;
    private static volatile boolean mixinApplied;

    private BridgeState() {
    }

    public static void setBaseUrl(String value) {
        baseUrl = value;
    }

    public static String baseUrl() {
        return baseUrl;
    }

    public static boolean available() {
        return baseUrl != null && !baseUrl.isBlank();
    }

    public static boolean earlyStarted() {
        return earlyStarted;
    }

    public static void markEarlyStarted() {
        earlyStarted = true;
    }

    public static void markMixinApplied() {
        mixinApplied = true;
    }

    public static boolean mixinApplied() {
        return mixinApplied;
    }

    public static String sessionHost() {
        String base = baseUrl;
        return base == null ? null : base + "/sessionserver";
    }

    public static String servicesHost() {
        String base = baseUrl;
        return base == null ? null : base + "/services";
    }
}
