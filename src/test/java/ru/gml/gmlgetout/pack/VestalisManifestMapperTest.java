package ru.gml.gmlgetout.pack;

import org.junit.jupiter.api.Test;
import ru.gml.gmlgetout.api.GmlModels;
import ru.gml.gmlgetout.util.Json;
import ru.gml.gmlgetout.util.Platform;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class VestalisManifestMapperTest {
    private static final String HASH_A = "a9993e364706816aba3e25717850c26c9cd0d89d";
    private static final String HASH_B = "da39a3ee5e6b4b0d3255bfef95601890afd80709";

    private static GmlModels.VestalisProfile profile() {
        GmlModels.VestalisProfile profile = new GmlModels.VestalisProfile();
        profile.name = "Aeronautics";
        profile.displayName = "All of Create Aeronautics";
        profile.description = "Create + Aeronautics";
        profile.gameVersion = "1.21.1";
        profile.launchVersion = "neoforge-21.1.268";
        profile.isEnabled = true;
        profile.recommendedRam = 6144;
        return profile;
    }

    private static GmlModels.VestalisFile file(String directory, long size, String hash) {
        GmlModels.VestalisFile file = new GmlModels.VestalisFile();
        file.name = directory.substring(directory.lastIndexOf('/') + 1);
        file.directory = directory;
        file.size = size;
        file.hash = hash;
        return file;
    }

    private static GmlModels.VestalisProfileInfo info() {
        GmlModels.VestalisProfileInfo info = new GmlModels.VestalisProfileInfo();
        info.profileName = "Aeronautics";
        info.displayName = "All of Create Aeronautics";
        info.description = "Create + Aeronautics";
        info.minecraftVersion = "1.21.1";
        info.clientVersion = "1.21.1";
        info.launchVersion = "neoforge-21.1.268";
        info.releativePath = "game data/Aeronautics";
        info.arguments = "--accessToken super-secret-access-token --uuid test";
        info.recommendedRam = 6144;
        info.files = List.of(
                file("/game data/Aeronautics/mods/a.jar", 123, HASH_A),
                file("game data/Aeronautics/config/a.toml", 45, HASH_B),
                file("/game data/Aeronautics/kubejs/startup.js", 10, HASH_B),
                file("/game data/Aeronautics/tacz/guns/data.json", 20, HASH_B),
                file("/game data/Aeronautics/resourcepacks/pack.zip", 30, HASH_B),
                file("/game data/Aeronautics/shaderpacks/shader.zip", 40, HASH_B),
                file("/game data/Aeronautics/servers.dat", 7, HASH_B),
                file("/game data/Aeronautics/../escape.txt", 1, HASH_B),
                file("/game data/Aeronautics/libraries/net/example/lib.jar", 5, HASH_B),
                file("/game data/Aeronautics/client/1.21.1/1.21.1.jar", 5, HASH_B),
                file("/game data/Aeronautics/logs/latest.log", 5, HASH_B),
                file("/game data/Aeronautics/options.txt", 5, HASH_B),
                file("/shared data/assets/objects/aa/obj", 999, HASH_A));
        return info;
    }

    @Test
    void profileEntryMapsVestalisSummary() {
        GmlModels.ProfileEntry entry = VestalisManifestMapper.toProfileEntry(profile());
        assertNotNull(entry);
        assertEquals("Aeronautics", entry.profileSlug);
        assertEquals("All of Create Aeronautics", entry.displayName);
        assertEquals("Create + Aeronautics", entry.description);
        assertTrue(entry.enabled);
        assertEquals("1.21.1", entry.minecraftVersion);
        assertEquals("neoforge", entry.loader);
        assertEquals("21.1.268", entry.loaderVersion);
        assertEquals(6144, entry.recommendedRam);
        assertNull(VestalisManifestMapper.toProfileEntry(null));
    }

    @Test
    void manifestKeepsUsefulProfileFoldersAndDropsLauncherGarbage() {
        GmlModels.ManifestPayload manifest = VestalisManifestMapper.toManifest("Aeronautics", info());
        assertEquals("Aeronautics", manifest.profileSlug);
        assertEquals("All of Create Aeronautics", manifest.profileName);
        assertTrue(manifest.manifestId.startsWith("vestalis-Aeronautics-"));
        assertEquals(12, manifest.revision.length());
        assertEquals(7, manifest.files.size());
        assertEquals("data/profiles/Aeronautics/config/a.toml", manifest.files.get(0).path);
        assertEquals("data/profiles/Aeronautics/kubejs/startup.js", manifest.files.get(1).path);
        assertEquals("data/profiles/Aeronautics/mods/a.jar", manifest.files.get(2).path);
        assertEquals("data/profiles/Aeronautics/resourcepacks/pack.zip", manifest.files.get(3).path);
        assertEquals("data/profiles/Aeronautics/servers.dat", manifest.files.get(4).path);
        assertEquals("data/profiles/Aeronautics/shaderpacks/shader.zip", manifest.files.get(5).path);
        assertEquals("data/profiles/Aeronautics/tacz/guns/data.json", manifest.files.get(6).path);
        assertTrue(manifest.files.stream().noneMatch(file -> file.path.contains("libraries")
                || file.path.contains("client") || file.path.contains("logs") || file.path.contains("shared data")
                || file.path.contains("options.txt") || file.path.contains("escape")));
        for (GmlModels.ManifestFile file : manifest.files) {
            assertEquals("sha-1", file.hashAlgorithm);
            assertEquals("required", file.policy);
        }

        GmlModels.ProfileEntry entry = VestalisManifestMapper.toProfileEntry(profile());
        ManifestView view = new ManifestView(entry, manifest, Platform.WINDOWS_X64);
        assertEquals("mods/a.jar", view.localPath("data/profiles/Aeronautics/mods/a.jar"));
        assertEquals("config/a.toml", view.localPath("data/profiles/Aeronautics/config/a.toml"));
        assertEquals(1, view.modsOnlyFiles().size());
        assertEquals("mods/a.jar", view.localPath(view.modsOnlyFiles().get(0).path));
        assertEquals(7, view.profileOnlyFiles().size());
        assertEquals("sha-1", view.hashAlgorithm());

        String text = Json.PRETTY.toJson(manifest);
        assertFalse(text.contains("super-secret-access-token"));
        assertFalse(text.contains("arguments"));
        assertFalse(text.contains("iconBase64"));
        assertFalse(text.contains("background\":\"http"));
    }

    @Test
    void revisionChangesWhenFileListChanges() {
        GmlModels.ManifestPayload first = VestalisManifestMapper.toManifest("Aeronautics", info());
        GmlModels.VestalisProfileInfo changed = info();
        changed.files = List.of(file("/game data/Aeronautics/mods/a.jar", 124, HASH_A));
        GmlModels.ManifestPayload second = VestalisManifestMapper.toManifest("Aeronautics", changed);
        assertNotEquals(first.revision, second.revision);
        assertNotEquals(first.manifestId, second.manifestId);
        assertEquals(first.revision, VestalisManifestMapper.toManifest("Aeronautics", info()).revision);
    }

    @Test
    void serverAddressIsReadFromServersDat() throws Exception {
        assertEquals("keks.vestalis.xyz:25570",
                VestalisServerList.primaryAddress(serversDat(true, "hidden.example:25565", "keks.vestalis.xyz:25570")));
        assertEquals("hidden.example:25565",
                VestalisServerList.primaryAddress(serversDat(false, "hidden.example:25565")));
        assertNull(VestalisServerList.primaryAddress(new byte[]{1, 2, 3}));
    }

    @Test
    void manifestTemplateProvidesServerAddress() {
        GmlModels.ManifestPayload manifest = VestalisManifestMapper.toManifest("Aeronautics", info(),
                "keks.vestalis.xyz:25570");
        assertNotNull(manifest.launchTemplate);
        assertNotNull(manifest.launchTemplate.server);
        GmlModels.ProfileEntry entry = VestalisManifestMapper.toProfileEntry(profile());
        ManifestView view = new ManifestView(entry, manifest, Platform.WINDOWS_X64);
        assertEquals("keks.vestalis.xyz:25570", view.serverAddress());
        assertNotNull(VestalisManifestMapper.serverDatFile("Aeronautics", info()));
    }

    private static byte[] serversDat(boolean firstHidden, String... ips) throws Exception {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        out.write(0x0a);
        writeUtf(out, "");
        out.write(0x09);
        writeUtf(out, "servers");
        out.write(0x0a);
        writeInt(out, ips.length);
        for (int i = 0; i < ips.length; i++) {
            out.write(0x08);
            writeUtf(out, "name");
            writeUtf(out, "Server " + i);
            out.write(0x08);
            writeUtf(out, "ip");
            writeUtf(out, ips[i]);
            out.write(0x01);
            writeUtf(out, "hidden");
            out.write(firstHidden && i == 0 ? 1 : 0);
            out.write(0x00);
        }
        out.write(0x00);
        return out.toByteArray();
    }

    private static void writeUtf(java.io.ByteArrayOutputStream out, String value) throws Exception {
        byte[] bytes = value.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        out.write((bytes.length >>> 8) & 0xff);
        out.write(bytes.length & 0xff);
        out.write(bytes);
    }

    private static void writeInt(java.io.ByteArrayOutputStream out, int value) {
        out.write((value >>> 24) & 0xff);
        out.write((value >>> 16) & 0xff);
        out.write((value >>> 8) & 0xff);
        out.write(value & 0xff);
    }

    @Test
    void invalidPathSegmentsAreSkipped() {
        assertEquals("data/profiles/TEST/mods/a.jar",
                VestalisManifestMapper.mapPath("TEST", "game data/TEST", "/game data/TEST/mods/a.jar"));
        assertNull(VestalisManifestMapper.mapPath("TEST", "game data/TEST", "/game data/TEST/../escape"));
        assertNull(VestalisManifestMapper.mapPath("TEST", "game data/TEST", "game data/TEST"));
    }
}
