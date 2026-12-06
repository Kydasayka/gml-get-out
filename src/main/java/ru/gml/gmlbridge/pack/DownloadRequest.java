package ru.gml.gmlbridge.pack;

import ru.gml.gmlbridge.util.Platform;

import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;

/** Immutable request built by GmlDownloadScreen. Path safety is enforced again by the download service. */
public final class DownloadRequest {
    public ManifestView view;
    public Path downloadRoot;
    public Path targetDir;
    public Path gameDir;
    public DownloadMode mode = DownloadMode.MODS_ONLY;
    public Platform platform = Platform.current();
    public boolean includeOptional = true;
    public boolean includeOptionalDependencies = true;
    public boolean stripProfilePrefix = true;
    public java.util.List<String> includeGlobs = java.util.List.of();
    public java.util.List<String> excludeGlobs = java.util.List.of();
    public int concurrency = 8;
    public boolean verifyHashes = true;
    public String hashAlgorithm = "blake3-256";
    public boolean resume = true;
    public String partSuffix = ".part";
    public boolean zipEnabled = true;
    public String zipCompression = "deflate";
    public boolean zipKeepManifest = true;
    public boolean zipKeepReport = true;
    public boolean zipKeepReadme = true;
    public boolean deleteStagingAfterZip = false;
    public boolean openFolderAfterFinish = true;
    public boolean keepZip = true;
    public long maxFileSizeBytes = 0;
    public int freeSpaceReservePercent = 10;
    public boolean verifyContentLength = true;
    public String zipNameTemplate = "{profile}-{revision}-{platform}.zip";
    public Set<String> enabledOptionalIds = new LinkedHashSet<>();
    public Set<String> selectedPaths = new LinkedHashSet<>();
    public java.util.List<String> extraManifestFiles = java.util.List.of();

    public DownloadRequest(ManifestView view, Path downloadRoot) {
        this.view = view;
        this.downloadRoot = downloadRoot;
        this.targetDir = downloadRoot.resolve(stagingName(view, platform));
    }

    public static String stagingName(ManifestView view, Platform platform) {
        return sanitize(view.slug()) + "-" + sanitize(view.revision()) + "-" + platform.platformId();
    }

    public String zipName() {
        return zipNameTemplate
                .replace("{profile}", sanitize(view.slug()))
                .replace("{revision}", sanitize(view.revision()))
                .replace("{platform}", platform.platformId());
    }

    public Path zipPath() {
        return downloadRoot.resolve(zipName());
    }

    private static String sanitize(String value) {
        return ru.gml.gmlbridge.util.IO.safeFileName(value == null ? "profile" : value);
    }

    public void recomputeTarget() {
        this.targetDir = downloadRoot.resolve(stagingName(view, platform));
    }
}
