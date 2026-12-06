package ru.gml.gmlgetout.pack;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import ru.gml.gmlgetout.api.GmlModels;
import ru.gml.gmlgetout.util.HashVerifier;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LockedContentDigestTest {
    private static GmlModels.ManifestPayload manifest() {
        GmlModels.ManifestPayload manifest = new GmlModels.ManifestPayload();
        manifest.manifestId = "b3:test";
        GmlModels.ManifestFile z = new GmlModels.ManifestFile();
        z.path = "b.jar";
        z.size = 2;
        z.hash = "h2";
        z.hashAlgorithm = "blake3-256";
        z.policy = "required";
        GmlModels.ManifestFile a = new GmlModels.ManifestFile();
        a.path = "a.jar";
        a.size = 1;
        a.hash = "h1";
        a.hashAlgorithm = "blake3-256";
        a.policy = "optional";
        a.optionalId = "opt";
        manifest.files = List.of(z, a);
        GmlModels.CleanupProtection cleanup = new GmlModels.CleanupProtection();
        cleanup.exactFiles = List.of("z.txt", "a.txt");
        cleanup.recursiveDirectories = List.of("logs", "config");
        manifest.cleanupProtection = cleanup;
        return manifest;
    }

    @Test
    void canonicalJsonSortsFilesAndCleanupLists() {
        String canonical = LockedContentDigest.canonicalJson(manifest());
        assertTrue(canonical.indexOf("\"path\":\"a.jar\"") < canonical.indexOf("\"path\":\"b.jar\""));
        assertTrue(canonical.indexOf("\"a.txt\"") < canonical.indexOf("\"z.txt\""));
        assertTrue(canonical.indexOf("\"config\"") < canonical.indexOf("\"logs\""));
        assertEquals(64, LockedContentDigest.compute(manifest()).length());
        assertEquals(
                "{\"cleanupProtection\":{\"exactFiles\":[\"a.txt\",\"z.txt\"],"
                        + "\"recursiveDirectories\":[\"config\",\"logs\"]},"
                        + "\"files\":[{\"hash\":\"h1\",\"hashAlgorithm\":\"blake3-256\",\"optionalId\":\"opt\","
                        + "\"path\":\"a.jar\",\"policy\":\"optional\",\"size\":1},"
                        + "{\"hash\":\"h2\",\"hashAlgorithm\":\"blake3-256\",\"path\":\"b.jar\","
                        + "\"policy\":\"required\",\"size\":2}]}",
                canonical);
    }

    @Test
    void digestIsStableAndOrderIndependent() {
        GmlModels.ManifestPayload first = manifest();
        GmlModels.ManifestPayload second = manifest();
        second.files = List.of(first.files.get(1), first.files.get(0));
        assertEquals(LockedContentDigest.compute(first), LockedContentDigest.compute(second));
        assertEquals(HashVerifier.blake3().hex(LockedContentDigest.canonicalJson(first)
                .getBytes(StandardCharsets.UTF_8)), LockedContentDigest.compute(first));
    }

    @Test
    void canonicalJsonEscapesPlusLikeSystemTextJson() {
        GmlModels.ManifestPayload manifest = manifest();
        manifest.files.get(0).path = "mods/a+b.jar";
        String canonical = LockedContentDigest.canonicalJson(manifest);
        assertTrue(canonical.contains("a\\u002Bb.jar"), canonical);
        assertFalse(canonical.contains("a+b.jar"));
    }

    @Test
    void changingAFileHashChangesTheDigest() {
        GmlModels.ManifestPayload changed = manifest();
        GmlModels.ManifestFile file = new GmlModels.ManifestFile();
        file.path = changed.files.get(1).path;
        file.size = changed.files.get(1).size;
        file.hash = "different";
        file.hashAlgorithm = changed.files.get(1).hashAlgorithm;
        file.policy = changed.files.get(1).policy;
        file.optionalId = changed.files.get(1).optionalId;
        changed.files = List.of(changed.files.get(0), file);
        assertNotEquals(LockedContentDigest.compute(manifest()), LockedContentDigest.compute(changed));
    }
}
