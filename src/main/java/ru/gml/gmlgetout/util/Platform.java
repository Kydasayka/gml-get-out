package ru.gml.gmlgetout.util;

import java.nio.file.Path;
import java.util.Locale;

/** Operating system and architecture detection. The RID values match the GML launcher contract. */
public enum Platform {
    WINDOWS_X64("windows-x64", "win-x64", "Windows x64"),
    LINUX_X64("linux-x64", "linux-x64", "Linux x64"),
    MACOS_X64("macos-x64", "osx-x64", "macOS x64"),
    MACOS_ARM64("macos-arm64", "osx-arm64", "macOS arm64");

    private final String platformId;
    private final String rid;
    private final String displayName;

    Platform(String platformId, String rid, String displayName) {
        this.platformId = platformId;
        this.rid = rid;
        this.displayName = displayName;
    }

    public String platformId() {
        return platformId;
    }

    public String rid() {
        return rid;
    }

    public String displayName() {
        return displayName;
    }

    public static Platform current() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        boolean arm64 = arch.contains("aarch64") || arch.contains("arm64");
        if (os.contains("win")) {
            return WINDOWS_X64;
        }
        if (os.contains("mac") || os.contains("darwin")) {
            return arm64 ? MACOS_ARM64 : MACOS_X64;
        }
        return LINUX_X64;
    }

    public static Platform parse(String value) {
        if (value == null || value.isBlank() || value.equalsIgnoreCase("auto")) {
            return current();
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        for (Platform platform : values()) {
            if (platform.platformId.equals(normalized) || platform.rid.equals(normalized)
                    || platform.name().toLowerCase(Locale.ROOT).equals(normalized)) {
                return platform;
            }
        }
        return current();
    }

    public static Path defaultDownloadRoot() {
        String home = System.getProperty("user.home", ".");
        return switch (current()) {
            case WINDOWS_X64 -> {
                String appData = System.getenv("APPDATA");
                yield Path.of(appData == null || appData.isBlank() ? home : appData, "GMLGetOut", "downloads");
            }
            case MACOS_X64, MACOS_ARM64 -> Path.of(home, "Library", "Application Support", "GMLGetOut", "downloads");
            case LINUX_X64 -> {
                String xdg = System.getenv("XDG_DATA_HOME");
                yield Path.of(xdg == null || xdg.isBlank() ? Path.of(home, ".local", "share").toString() : xdg,
                        "gml-get-out", "downloads");
            }
        };
    }

    public static Path defaultCacheRoot() {
        return defaultDownloadRoot().getParent().resolve("cache");
    }

    public static boolean isWindows() {
        return current() == WINDOWS_X64;
    }
}
