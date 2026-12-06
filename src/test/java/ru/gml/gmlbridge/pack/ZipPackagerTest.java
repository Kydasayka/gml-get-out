package ru.gml.gmlbridge.pack;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import ru.gml.gmlbridge.util.CancellationToken;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.*;

class ZipPackagerTest {
    @Test
    void createsAtomicZipWithSanitizedEntries() throws Exception {
        Path root = Files.createTempDirectory("gmlbridge-zip");
        Path staging = root.resolve("staging");
        Path zip = root.resolve("pack.zip");
        try {
            Files.createDirectories(staging.resolve("mods"));
            Files.writeString(staging.resolve("mods/a.jar"), "abc");
            Files.writeString(staging.resolve("README.txt"), "existing");
            ZipPackager.Options options = new ZipPackager.Options("demo", "7", "windows-x64", true,
                    true, true, true, new JsonObject(), new JsonObject());
            ZipPackager.Result result = ZipPackager.create(staging, zip, options, new CancellationToken(), bytes -> {
            });
            assertTrue(Files.isRegularFile(zip));
            assertEquals(4, result.entries()); // a.jar, existing README.txt, manifest.json, report.json
            try (ZipFile file = new ZipFile(zip.toFile())) {
                assertNotNull(file.getEntry("mods/a.jar"));
                assertNotNull(file.getEntry("manifest.json"));
                assertNotNull(file.getEntry("download-report.json"));
                assertNull(file.getEntry("../escape"));
            }
        } finally {
            ru.gml.gmlbridge.util.IO.deleteRecursively(root);
        }
    }

    @Test
    void storedCompressionProducesReadableEntries() throws Exception {
        Path root = Files.createTempDirectory("gmlbridge-zip-store");
        Path staging = root.resolve("staging");
        Path zip = root.resolve("pack.zip");
        try {
            Files.createDirectories(staging.resolve("mods"));
            Files.writeString(staging.resolve("mods/a.jar"), "stored-data", StandardCharsets.UTF_8);
            ZipPackager.create(staging, zip, new ZipPackager.Options("demo", "1", "linux-x64", false,
                    false, false, false, null, null), new CancellationToken(), bytes -> {
            });
            try (ZipFile file = new ZipFile(zip.toFile())) {
                var entry = file.getEntry("mods/a.jar");
                assertNotNull(entry);
                assertEquals("stored-data", new String(file.getInputStream(entry).readAllBytes(), StandardCharsets.UTF_8));
            }
        } finally {
            ru.gml.gmlbridge.util.IO.deleteRecursively(root);
        }
    }

    @Test
    void noPartFileRemainsAfterSuccess() throws Exception {
        Path root = Files.createTempDirectory("gmlbridge-zip-part");
        Path staging = root.resolve("staging");
        Path zip = root.resolve("pack.zip");
        try {
            Files.createDirectories(staging);
            Files.writeString(staging.resolve("a.txt"), "x");
            ZipPackager.create(staging, zip, new ZipPackager.Options("p", "r", "windows-x64", true,
                    false, false, false, null, null), new CancellationToken(), bytes -> {
            });
            assertFalse(Files.exists(root.resolve("pack.zip.part")));
        } finally {
            ru.gml.gmlbridge.util.IO.deleteRecursively(root);
        }
    }
}
