package ru.gml.gmlgetout.pack;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.gml.gmlgetout.api.GmlModels;
import ru.gml.gmlgetout.util.CancellationToken;
import ru.gml.gmlgetout.util.Platform;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class GameInstallerTest {
    @TempDir
    Path tempDir;

    private static GmlModels.ManifestFile file(String path) {
        GmlModels.ManifestFile file = new GmlModels.ManifestFile();
        file.path = path;
        file.size = 1;
        file.hash = "hash";
        file.hashAlgorithm = "sha-1";
        file.sourceId = "hash";
        return file;
    }

    private static PackComparator.Row row(GmlModels.ManifestFile file, PackComparator.Status status) {
        return new PackComparator.Row(file, null, status, null, PackComparator.CatalogInfo.EMPTY);
    }

    private static ManifestView view() {
        GmlModels.ProfileEntry profile = new GmlModels.ProfileEntry();
        profile.profileSlug = "Aeronautics";
        profile.displayName = "All of Create Aeronautics";
        GmlModels.ManifestPayload manifest = new GmlModels.ManifestPayload();
        manifest.profileSlug = "Aeronautics";
        manifest.profileName = "All of Create Aeronautics";
        manifest.manifestId = "vestalis-Aeronautics-test";
        manifest.revision = "test";
        manifest.files = new ArrayList<>(List.of(
                file("data/profiles/Aeronautics/mods/a.jar"),
                file("data/profiles/Aeronautics/config/a.toml"),
                file("data/profiles/Aeronautics/resourcepacks/pack.zip"),
                file("data/profiles/Aeronautics/shaderpacks/shader.zip"),
                file("data/profiles/Aeronautics/datapacks/data.zip"),
                file("data/profiles/Aeronautics/servers.dat")));
        return new ManifestView(profile, manifest, Platform.WINDOWS_X64);
    }

    @Test
    void onlyMissingModsJarsAreInstallable() {
        ManifestView view = view();
        List<PackComparator.Row> rows = List.of(
                row(view.allFiles().get(0), PackComparator.Status.MISSING),
                row(view.allFiles().get(1), PackComparator.Status.MISSING),
                row(view.allFiles().get(2), PackComparator.Status.MISSING),
                row(view.allFiles().get(3), PackComparator.Status.HASH_MISMATCH),
                row(view.allFiles().get(4), PackComparator.Status.MISSING_OPTIONAL),
                row(view.allFiles().get(5), PackComparator.Status.MISSING),
                row(view.allFiles().get(0), PackComparator.Status.OK));
        List<PackComparator.Row> installable = GameInstaller.installableRows(view, rows);
        assertEquals(1, installable.size());
        assertEquals("data/profiles/Aeronautics/mods/a.jar", installable.get(0).file().path);

        assertTrue(GameInstaller.isInstallableMod(view, view.allFiles().get(0)));
        assertFalse(GameInstaller.isInstallableMod(view, view.allFiles().get(1)));
        assertFalse(GameInstaller.isInstallableMod(view, view.allFiles().get(2)));
        assertFalse(GameInstaller.isInstallableMod(view, view.allFiles().get(5)));
    }

    @Test
    void installMissingIgnoresNonModFilesInsteadOfReportingErrors() {
        ManifestView view = view();
        List<PackComparator.Row> nonModRows = List.of(
                row(view.allFiles().get(1), PackComparator.Status.MISSING),
                row(view.allFiles().get(2), PackComparator.Status.MISSING),
                row(view.allFiles().get(3), PackComparator.Status.MISSING),
                row(view.allFiles().get(4), PackComparator.Status.MISSING),
                row(view.allFiles().get(5), PackComparator.Status.MISSING));
        GameInstaller.Result result = new GameInstaller(null)
                .installMissing(view, tempDir, nonModRows, CancellationToken.none()).join();
        assertEquals(0, result.installed());
        assertTrue(result.errors().isEmpty());
        assertTrue(result.success());
    }
}
