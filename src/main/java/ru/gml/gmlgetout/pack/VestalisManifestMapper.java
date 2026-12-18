package ru.gml.gmlgetout.pack;

import ru.gml.gmlgetout.api.GmlModels;
import ru.gml.gmlgetout.util.HashVerifier;
import ru.gml.gmlgetout.util.TimeFormat;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Converts the Vestalis Launcher profile list and profile info payloads into the same pure catalog/manifest models
 * used by the GML pack screens and downloader. Vestalis profile files are mapped to
 * {@code data/profiles/<profile>/<relative>} so existing mode filters (mods-only, profile-only) keep working.
 *
 * <p>Only useful modpack content under the profile's {@code game data/<profile>/} directory is kept: mods, configs,
 * kubejs/scripts, resource/shader packs, datapacks, TACZ gun packs, global packs and servers.dat. Launcher runtime
 * and asset objects ({@code shared data/assets/objects}, Java runtime), libraries, client versions, logs, caches,
 * saves and licenses are deliberately dropped.</p>
 */
public final class VestalisManifestMapper {
    public static final String HASH_ALGORITHM = "sha-1";
    private static final String PROFILE_PREFIX = "data/profiles/";

    private static final Set<String> KEEP_TOP_LEVEL_DIRS = Set.of(
            "mods",
            "config",
            "configs",
            "defaultconfigs",
            "configureddefaults",
            "kubejs",
            "scripts",
            "resourcepacks",
            "shaderpacks",
            "datapacks",
            "data",
            "local",
            "tacz",
            "global_packs",
            "openloader",
            "patchouli_books"
    );
    private static final Set<String> KEEP_ROOT_FILES = Set.of("servers.dat");

    private VestalisManifestMapper() {
    }

    public static GmlModels.ProfileEntry toProfileEntry(GmlModels.VestalisProfile source) {
        if (source == null || source.name == null || source.name.isBlank()) {
            return null;
        }
        GmlModels.ProfileEntry entry = new GmlModels.ProfileEntry();
        entry.profileSlug = source.name.trim();
        entry.displayName = source.displayName == null || source.displayName.isBlank()
                ? entry.profileSlug : source.displayName.trim();
        entry.description = source.description == null ? "" : source.description;
        entry.enabled = source.isEnabled;
        entry.minecraftVersion = source.gameVersion;
        entry.loader = loaderName(source.launchVersion, source.loader);
        entry.loaderVersion = loaderVersion(source.launchVersion);
        entry.recommendedRam = source.recommendedRam;
        entry.generatedAt = source.createDate;
        return entry;
    }

    public static GmlModels.ManifestPayload toManifest(String slug, GmlModels.VestalisProfileInfo info) {
        return toManifest(slug, info, null);
    }

    public static GmlModels.ManifestPayload toManifest(String slug, GmlModels.VestalisProfileInfo info,
                                                      String serverAddress) {
        if (slug == null || slug.isBlank()) {
            throw new IllegalArgumentException("Vestalis profile name is required");
        }
        if (info == null) {
            throw new IllegalArgumentException("Vestalis profile info is empty");
        }
        String profileSlug = slug.trim();
        String profileName = info.profileName == null || info.profileName.isBlank()
                ? profileSlug : info.profileName.trim();
        GmlModels.ManifestPayload manifest = new GmlModels.ManifestPayload();
        manifest.schemaVersion = 1;
        manifest.profileSlug = profileSlug;
        manifest.profileName = info.displayName == null || info.displayName.isBlank()
                ? profileName : info.displayName.trim();
        manifest.generatedAt = TimeFormat.nowIso();

        String profileRoot = normalizeRoot(info.releativePath);
        if (profileRoot.isEmpty()) {
            profileRoot = normalizeRoot("game data/" + profileName);
        }
        List<GmlModels.ManifestFile> files = mapFiles(profileSlug, profileRoot, info.files);
        manifest.files = files;

        String digest = digest(profileSlug, info, files, serverAddress);
        manifest.revision = digest.substring(0, 12);
        manifest.manifestId = "vestalis-" + profileSlug + "-" + digest.substring(0, 16);

        GmlModels.ProfileSettings settings = new GmlModels.ProfileSettings();
        settings.description = info.description == null ? "" : info.description;
        settings.minecraftVersion = info.minecraftVersion;
        settings.loader = loaderName(info.launchVersion, info.loader);
        settings.loaderVersion = loaderVersion(info.launchVersion);
        settings.recommendedRam = info.recommendedRam;
        settings.enabled = true;
        manifest.profileSettings = settings;
        GmlModels.Server server = parseServer(serverAddress);
        if (server != null) {
            GmlModels.LaunchTemplate template = new GmlModels.LaunchTemplate();
            template.schemaVersion = 1;
            template.profileSlug = profileSlug;
            template.server = server;
            manifest.launchTemplate = template;
        }
        return manifest;
    }

    /** Finds the profile's servers.dat entry in the Vestalis file list, if present. */
    public static GmlModels.VestalisFile serverDatFile(String slug, GmlModels.VestalisProfileInfo info) {
        if (slug == null || slug.isBlank() || info == null || info.files == null) {
            return null;
        }
        String profileRoot = normalizeRoot(info.releativePath);
        if (profileRoot.isEmpty()) {
            String profileName = info.profileName == null || info.profileName.isBlank()
                    ? slug.trim() : info.profileName.trim();
            profileRoot = normalizeRoot("game data/" + profileName);
        }
        String expected = PROFILE_PREFIX + slug.trim() + "/servers.dat";
        for (GmlModels.VestalisFile file : info.files) {
            if (file == null || file.hash == null || file.hash.isBlank()) {
                continue;
            }
            String mapped = mapPath(slug.trim(), profileRoot, file.directory);
            if (mapped != null && mapped.equalsIgnoreCase(expected)) {
                return file;
            }
        }
        return null;
    }

    private static GmlModels.Server parseServer(String address) {
        if (address == null || address.isBlank()) {
            return null;
        }
        String value = address.trim();
        String host = value;
        int port = 25565;
        String portText = null;
        if (value.startsWith("[")) {
            int close = value.indexOf(']');
            if (close > 1) {
                host = value.substring(1, close);
                if (close + 2 < value.length() && value.charAt(close + 1) == ':') {
                    portText = value.substring(close + 2);
                }
            }
        } else {
            int colon = value.lastIndexOf(':');
            if (colon > 0 && colon < value.length() - 1 && value.indexOf(':') == colon) {
                host = value.substring(0, colon);
                portText = value.substring(colon + 1);
            }
        }
        if (portText != null) {
            try {
                int parsed = Integer.parseInt(portText);
                if (parsed > 0 && parsed <= 65535) {
                    port = parsed;
                }
            } catch (NumberFormatException ignored) {
            }
        }
        if (host.isBlank()) {
            return null;
        }
        GmlModels.Server server = new GmlModels.Server();
        server.host = host;
        server.port = port;
        return server;
    }

    static List<GmlModels.ManifestFile> mapFiles(String slug, String profileRoot, List<GmlModels.VestalisFile> source) {
        Map<String, GmlModels.ManifestFile> unique = new LinkedHashMap<>();
        if (source != null) {
            for (GmlModels.VestalisFile raw : source) {
                if (raw == null) {
                    continue;
                }
                String manifestPath = mapPath(slug, profileRoot, raw.directory);
                if (manifestPath == null || manifestPath.isBlank() || unique.containsKey(manifestPath.toLowerCase(Locale.ROOT))) {
                    continue;
                }
                String hash = raw.hash == null ? "" : raw.hash.trim().toLowerCase(Locale.ROOT);
                GmlModels.ManifestFile file = new GmlModels.ManifestFile();
                file.path = manifestPath;
                file.size = Math.max(0L, raw.size);
                file.hashAlgorithm = HASH_ALGORITHM;
                file.hash = hash;
                file.sourceId = hash;
                file.policy = "required";
                unique.put(manifestPath.toLowerCase(Locale.ROOT), file);
            }
        }
        List<GmlModels.ManifestFile> files = new ArrayList<>(unique.values());
        files.sort(Comparator.comparing(file -> file.path, String.CASE_INSENSITIVE_ORDER));
        return files;
    }

    static String mapPath(String slug, String profileRoot, String rawDirectory) {
        String directory = normalizeRelative(rawDirectory);
        if (directory.isEmpty()) {
            return null;
        }
        String root = normalizeRoot(profileRoot);
        if (!root.isEmpty() && directory.equals(root)) {
            return null;
        }
        if (!root.isEmpty() && directory.startsWith(root + "/")) {
            String relative = normalizeRelative(directory.substring(root.length() + 1));
            if (relative.isEmpty() || !keepProfilePath(relative)) {
                return null;
            }
            return PROFILE_PREFIX + slug + "/" + relative;
        }
        // shared data (objects/runtime/assets), libraries, client versions and other profiles are never part of
        // the downloadable modpack manifest.
        return null;
    }

    private static boolean keepProfilePath(String relative) {
        int slash = relative.indexOf('/');
        if (slash < 0) {
            return KEEP_ROOT_FILES.contains(relative.toLowerCase(Locale.ROOT));
        }
        String top = relative.substring(0, slash).toLowerCase(Locale.ROOT);
        return KEEP_TOP_LEVEL_DIRS.contains(top);
    }

    private static String normalizeRoot(String value) {
        String normalized = normalizeRelative(value);
        return normalized;
    }

    private static String normalizeRelative(String value) {
        if (value == null) {
            return "";
        }
        String normalized = value.replace('\\', '/');
        List<String> segments = new ArrayList<>();
        for (String segment : normalized.split("/")) {
            if (segment.isEmpty() || segment.equals(".")) {
                continue;
            }
            if (segment.equals("..") || segment.indexOf('\0') >= 0) {
                return "";
            }
            segments.add(segment);
        }
        return String.join("/", segments);
    }

    private static String digest(String slug, GmlModels.VestalisProfileInfo info, List<GmlModels.ManifestFile> files,
                                 String serverAddress) {
        StringBuilder builder = new StringBuilder();
        builder.append(slug).append('\n')
                .append(nullSafe(info.minecraftVersion)).append('\n')
                .append(nullSafe(info.clientVersion)).append('\n')
                .append(nullSafe(info.launchVersion)).append('\n')
                .append(normalizeRoot(info.releativePath)).append('\n')
                .append(nullSafe(serverAddress)).append('\n');
        for (GmlModels.ManifestFile file : files) {
            builder.append(file.path).append('\t')
                    .append(file.size).append('\t')
                    .append(nullSafe(file.hash)).append('\n');
        }
        return HashVerifier.sha256().hex(builder.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static String loaderName(String launchVersion, int numericLoader) {
        String prefix = launchVersion == null ? "" : launchVersion.trim();
        int dash = prefix.indexOf('-');
        if (dash > 0) {
            return prefix.substring(0, dash);
        }
        return numericLoader >= 0 ? String.valueOf(numericLoader) : "";
    }

    private static String loaderVersion(String launchVersion) {
        String value = launchVersion == null ? "" : launchVersion.trim();
        int dash = value.indexOf('-');
        return dash >= 0 && dash + 1 < value.length() ? value.substring(dash + 1) : "";
    }

    private static String nullSafe(String value) {
        return value == null ? "" : value;
    }
}
