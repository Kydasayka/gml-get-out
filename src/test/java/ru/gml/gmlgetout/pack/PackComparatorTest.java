package ru.gml.gmlgetout.pack;

import org.junit.jupiter.api.Test;
import ru.gml.gmlgetout.api.GmlModels;
import ru.gml.gmlgetout.util.Platform;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PackComparatorTest {
    static GmlModels.ManifestFile file(String path, long size, String hash, String policy, String optionalId) {
        GmlModels.ManifestFile file = new GmlModels.ManifestFile();
        file.path = path;
        file.size = size;
        file.hash = hash;
        file.hashAlgorithm = "blake3-256";
        file.policy = policy;
        file.optionalId = optionalId;
        file.sourceId = "src-" + path.hashCode();
        return file;
    }

    static ManifestView view() {
        GmlModels.ProfileEntry profile = new GmlModels.ProfileEntry();
        profile.profileSlug = "demo";
        profile.displayName = "Demo";
        GmlModels.ManifestPayload manifest = new GmlModels.ManifestPayload();
        manifest.profileSlug = "demo";
        manifest.profileName = "Demo";
        manifest.manifestId = "b3:demo";
        manifest.revision = "7";
        manifest.files = new ArrayList<>(List.of(
                file("data/profiles/demo/mods/a.jar", 3, "h1", "required", null),
                file("data/profiles/demo/mods/b.jar", 3, "h2", "optional", "opt-b"),
                file("data/profiles/demo/mods/c.jar", 3, "h3", "optional", "opt-c")));
        GmlModels.OptionalComponent b = new GmlModels.OptionalComponent();
        b.optionalId = "opt-b";
        b.displayName = "B";
        b.filePaths = List.of("data/profiles/demo/mods/b.jar");
        b.defaultEnabled = true;
        GmlModels.OptionalComponent c = new GmlModels.OptionalComponent();
        c.optionalId = "opt-c";
        c.displayName = "C";
        c.filePaths = List.of("data/profiles/demo/mods/c.jar");
        manifest.optionalComponents = List.of(b, c);
        return new ManifestView(profile, manifest, Platform.WINDOWS_X64);
    }

    static LocalPackScanner.LocalFile local(String path, long size, String hash, boolean disabled) {
        return new LocalPackScanner.LocalFile(path, java.nio.file.Path.of(path), size, 0L, disabled, hash,
                ModMetadataReader.ModInfo.empty());
    }

    @Test
    void detectsMissingDisabledExtraAndOk() {
        ManifestView view = view();
        List<LocalPackScanner.LocalFile> local = List.of(
                local("mods/a.jar", 3, "h1", false),
                local("mods/b.jar", 3, "h2", false),
                local("mods/extra.jar", 1, "x", false));
        PackComparator.Result result = PackComparator.compare(view, local, Set.of("opt-b", "opt-c"), true, true,
                PackComparator.CatalogLookup.empty());
        assertEquals(PackComparator.Status.OK, status(result, "a.jar"));
        assertEquals(PackComparator.Status.OK, status(result, "b.jar"));
        assertEquals(PackComparator.Status.MISSING_OPTIONAL, status(result, "c.jar"));
        assertTrue(result.rows().stream().anyMatch(row -> row.status() == PackComparator.Status.EXTRA));
        assertEquals(1, result.summary().extras());
        assertEquals(1, result.summary().missing());
    }

    @Test
    void disabledOptionalIsReported() {
        PackComparator.Result result = PackComparator.compare(view(),
                List.of(local("mods/a.jar", 3, "h1", false)),
                Set.of(), true, true, PackComparator.CatalogLookup.empty());
        assertEquals(PackComparator.Status.OPTIONAL_DISABLED, status(result, "b.jar"));
        assertEquals(PackComparator.Status.OPTIONAL_DISABLED, status(result, "c.jar"));
        assertEquals(2, result.summary().optionalDisabled());
    }

    @Test
    void hashMismatchWinsOverSizeMatch() {
        PackComparator.Result result = PackComparator.compare(view(),
                List.of(local("mods/a.jar", 3, "wrong", false)),
                Set.of("opt-b", "opt-c"), true, true, PackComparator.CatalogLookup.empty());
        assertEquals(PackComparator.Status.HASH_MISMATCH, status(result, "a.jar"));
        assertEquals(1, result.summary().mismatch());
    }

    @Test
    void disabledLocalOptionalIsTreatedAsMissing() {
        PackComparator.Result result = PackComparator.compare(view(),
                List.of(local("mods/a.jar", 3, "h1", false), local("mods/b.jar", 3, "h2", true)),
                Set.of("opt-b", "opt-c"), true, true, PackComparator.CatalogLookup.empty());
        assertEquals(PackComparator.Status.MISSING_OPTIONAL, status(result, "b.jar"));
    }

    @Test
    void platformOtherIsExcludedFromFilteredView() {
        ManifestView view = view();
        assertEquals(Set.of(), view.platformPaths());
        assertEquals(3, view.platformFiles().size());
        assertFalse(view.isPlatformOther(view.allFiles().get(0)));
    }

    private static PackComparator.Status status(PackComparator.Result result, String suffix) {
        return result.rows().stream()
                .filter(row -> row.path() != null && row.path().endsWith(suffix))
                .map(PackComparator.Row::status)
                .findFirst().orElseThrow();
    }
}
