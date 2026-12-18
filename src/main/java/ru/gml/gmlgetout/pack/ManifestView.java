package ru.gml.gmlgetout.pack;

import ru.gml.gmlgetout.api.GmlModels;
import ru.gml.gmlgetout.util.Platform;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Resolved manifest for one profile + platform. Pure data, no Minecraft dependencies. */
public final class ManifestView {
    private final GmlModels.ProfileEntry profile;
    private final GmlModels.ManifestPayload manifest;
    private final Platform platform;
    private final GmlModels.PlatformVariant variant;
    private final String profilePrefix;
    private final List<GmlModels.ManifestFile> allFiles;
    private final List<GmlModels.ManifestFile> platformFiles;
    private final Set<String> platformPaths;
    private final GmlModels.RuntimePosturePolicy posturePolicy;
    private final GmlModels.LaunchTemplate launchTemplate;
    private final Map<String, GmlModels.ManifestFile> byPath;
    private final Map<String, GmlModels.OptionalComponent> optionalById;
    private final Map<String, GmlModels.ManifestFile> bySourceId;

    public ManifestView(GmlModels.ProfileEntry profile, GmlModels.ManifestPayload manifest, Platform platform) {
        this.profile = profile;
        this.manifest = manifest;
        this.platform = platform;
        this.profilePrefix = "data/profiles/" + (profile == null ? manifest.profileSlug : profile.profileSlug) + "/";
        this.allFiles = manifest.files == null ? List.of() : List.copyOf(manifest.files);
        this.variant = chooseVariant(manifest, platform);
        this.platformPaths = variant == null ? Set.of() : new LinkedHashSet<>(variant.selectedFilePaths == null
                ? List.of() : variant.selectedFilePaths);
        List<GmlModels.ManifestFile> selected = new ArrayList<>();
        if (variant != null) {
            for (GmlModels.ManifestFile file : allFiles) {
                if (platformPaths.contains(file.path)) {
                    selected.add(file);
                }
            }
        } else {
            selected.addAll(allFiles);
        }
        this.platformFiles = List.copyOf(selected);
        this.posturePolicy = variant != null && variant.runtimePosturePolicy != null
                ? variant.runtimePosturePolicy : manifest.runtimePosturePolicy;
        this.launchTemplate = variant != null && variant.launchTemplate != null
                ? variant.launchTemplate : manifest.launchTemplate;
        Map<String, GmlModels.ManifestFile> pathMap = new LinkedHashMap<>();
        for (GmlModels.ManifestFile file : allFiles) {
            if (file.path != null) {
                pathMap.put(file.path, file);
            }
        }
        this.byPath = Map.copyOf(pathMap);
        Map<String, GmlModels.OptionalComponent> optionalMap = new LinkedHashMap<>();
        if (manifest.optionalComponents != null) {
            for (GmlModels.OptionalComponent component : manifest.optionalComponents) {
                if (component.optionalId != null) {
                    optionalMap.put(component.optionalId, component);
                }
            }
        }
        this.optionalById = Map.copyOf(optionalMap);
        Map<String, GmlModels.ManifestFile> sourceMap = new LinkedHashMap<>();
        for (GmlModels.ManifestFile file : allFiles) {
            if (file.sourceId != null) {
                sourceMap.put(file.sourceId, file);
            }
        }
        this.bySourceId = Map.copyOf(sourceMap);
    }

    private static GmlModels.PlatformVariant chooseVariant(GmlModels.ManifestPayload manifest, Platform platform) {
        if (manifest.platformVariants == null) {
            return null;
        }
        for (GmlModels.PlatformVariant candidate : manifest.platformVariants) {
            if (candidate.platform != null && candidate.platform.equalsIgnoreCase(platform.platformId())) {
                return candidate;
            }
        }
        return null;
    }

    public GmlModels.ProfileEntry profile() {
        return profile;
    }

    public GmlModels.ManifestPayload manifest() {
        return manifest;
    }

    public Platform platform() {
        return platform;
    }

    public GmlModels.PlatformVariant variant() {
        return variant;
    }

    public String slug() {
        return profile != null && profile.profileSlug != null ? profile.profileSlug : manifest.profileSlug;
    }

    public String displayName() {
        return profile != null && profile.displayName != null && !profile.displayName.isBlank()
                ? profile.displayName : manifest.profileName;
    }

    public String revision() {
        return manifest.revision;
    }

    public String manifestId() {
        return manifest.manifestId;
    }

    /** Hash algorithm declared by manifest files, or an empty string when the deployment relies on config. */
    public String hashAlgorithm() {
        for (GmlModels.ManifestFile file : allFiles) {
            if (file.hash != null && !file.hash.isBlank() && file.hashAlgorithm != null
                    && !file.hashAlgorithm.isBlank()) {
                return file.hashAlgorithm;
            }
        }
        return "";
    }

    public String profilePrefix() {
        return profilePrefix;
    }

    public List<GmlModels.ManifestFile> allFiles() {
        return allFiles;
    }

    public List<GmlModels.ManifestFile> platformFiles() {
        return platformFiles;
    }

    public Set<String> platformPaths() {
        return platformPaths;
    }

    public boolean isPlatformOther(GmlModels.ManifestFile file) {
        return !platformPaths.isEmpty() && file.path != null && !platformPaths.contains(file.path);
    }

    public GmlModels.RuntimePosturePolicy posturePolicy() {
        return posturePolicy;
    }

    public GmlModels.LaunchTemplate launchTemplate() {
        return launchTemplate;
    }

    public Map<String, GmlModels.ManifestFile> byPath() {
        return byPath;
    }

    public Map<String, GmlModels.OptionalComponent> optionalById() {
        return optionalById;
    }

    public Map<String, GmlModels.ManifestFile> bySourceId() {
        return bySourceId;
    }

    public List<GmlModels.OptionalComponent> optionalComponents() {
        return manifest.optionalComponents == null ? List.of() : manifest.optionalComponents;
    }

    public GmlModels.OptionalComponent optional(String optionalId) {
        return optionalId == null ? null : optionalById.get(optionalId);
    }

    /** Maps a manifest path to a path relative to the game/download root. */
    public String localPath(String manifestPath) {
        if (manifestPath == null) {
            return null;
        }
        String value = manifestPath.replace('\\', '/');
        while (value.startsWith("/")) {
            value = value.substring(1);
        }
        if (value.startsWith(profilePrefix)) {
            return value.substring(profilePrefix.length());
        }
        String alternate = "profiles/" + slug() + "/";
        if (value.startsWith(alternate)) {
            return value.substring(alternate.length());
        }
        return value;
    }

    public String manifestPathForLocal(String relative) {
        String value = relative.replace('\\', '/');
        while (value.startsWith("/")) {
            value = value.substring(1);
        }
        if (byPath.containsKey(value)) {
            return value;
        }
        String candidate = profilePrefix + value;
        return byPath.containsKey(candidate) ? candidate : value;
    }

    public List<GmlModels.ManifestFile> modsOnlyFiles() {
        List<GmlModels.ManifestFile> result = new ArrayList<>();
        for (GmlModels.ManifestFile file : platformFiles) {
            String local = localPath(file.path);
            if (local != null && local.regionMatches(true, 0, "mods/", 0, 5)
                    && local.toLowerCase(java.util.Locale.ROOT).endsWith(".jar")) {
                result.add(file);
            }
        }
        return result;
    }

    public List<GmlModels.ManifestFile> profileOnlyFiles() {
        List<GmlModels.ManifestFile> result = new ArrayList<>();
        for (GmlModels.ManifestFile file : platformFiles) {
            String path = file.path == null ? "" : file.path.replace('\\', '/');
            if (path.startsWith(profilePrefix)) {
                result.add(file);
            }
        }
        return result;
    }

    public Set<String> defaultOptionalIds() {
        Set<String> ids = new LinkedHashSet<>();
        for (GmlModels.OptionalComponent component : optionalComponents()) {
            if (component.defaultEnabled && component.optionalId != null) {
                ids.add(component.optionalId);
            }
        }
        return ids;
    }

    public Set<String> optionalClosure(Set<String> requested, boolean includeDependencies) {
        Set<String> result = new LinkedHashSet<>(requested == null ? Set.of() : requested);
        if (!includeDependencies) {
            return result;
        }
        boolean changed = true;
        while (changed) {
            changed = false;
            for (String id : new ArrayList<>(result)) {
                GmlModels.OptionalComponent component = optionalById.get(id);
                if (component == null || component.requires == null) {
                    continue;
                }
                for (String dependency : component.requires) {
                    if (dependency != null && result.add(dependency)) {
                        changed = true;
                    }
                }
            }
        }
        return result;
    }

    public Map<String, GmlModels.ManifestFile> filesByOptionalId(Set<String> optionalIds) {
        Map<String, GmlModels.ManifestFile> result = new HashMap<>();
        if (optionalIds == null) {
            return result;
        }
        for (GmlModels.OptionalComponent component : optionalComponents()) {
            if (!optionalIds.contains(component.optionalId) || component.filePaths == null) {
                continue;
            }
            for (String path : component.filePaths) {
                GmlModels.ManifestFile file = byPath.get(path);
                if (file != null) {
                    result.put(path, file);
                }
            }
        }
        return result;
    }

    public String serverAddress() {
        if (launchTemplate == null || launchTemplate.server == null) {
            return null;
        }
        String host = launchTemplate.server.host;
        int port = launchTemplate.server.port;
        if (host == null || host.isBlank()) {
            return null;
        }
        return port > 0 && port != 25565 ? host + ":" + port : host;
    }
}
