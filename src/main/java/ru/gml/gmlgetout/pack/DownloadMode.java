package ru.gml.gmlgetout.pack;

import java.util.Locale;

public enum DownloadMode {
    MODS_ONLY("mods-only"),
    PROFILE_ONLY("profile-only"),
    FULL_MANIFEST("full-manifest"),
    MISSING_ONLY("missing-only"),
    SELECTED_FILES("selected-files");

    private final String id;

    DownloadMode(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static DownloadMode parse(String value) {
        if (value == null) {
            return MODS_ONLY;
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        for (DownloadMode mode : values()) {
            if (mode.id.equals(normalized) || mode.name().equalsIgnoreCase(normalized)) {
                return mode;
            }
        }
        return MODS_ONLY;
    }
}
