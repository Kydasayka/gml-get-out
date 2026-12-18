package ru.gml.gmlgetout.preset;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.gml.gmlgetout.util.Http;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PresetStoreTest {
    @TempDir
    Path tempDir;

    @Test
    void builtInPresetsAreBundledAndValid() {
        PresetStore store = new PresetStore(tempDir);
        PresetStore.LoadResult loaded = store.loadAll(true);
        assertTrue(loaded.errors().isEmpty(), () -> String.join("; ", loaded.errors()));
        assertTrue(loaded.presets().stream().anyMatch(preset -> preset.id().equals("default")
                && preset.builtin()));
        assertTrue(loaded.presets().stream().anyMatch(preset -> preset.id().equals("x-client-signature-example")
                && preset.hasPackets()));
        assertTrue(loaded.presets().stream().anyMatch(preset -> preset.id().equals("vestalis-2026-12-18")
                && preset.hasPackets()));
    }

    @Test
    void index304StillRefreshesPresetFiles() throws Exception {
        MockWebServer server = new MockWebServer();
        try {
            server.enqueue(new MockResponse().setHeader("Content-Type", "application/json")
                    .setHeader("ETag", "\"idx-1\"")
                    .setBody("{\"presets\":[\"preset.json\"]}"));
            server.enqueue(new MockResponse().setHeader("Content-Type", "application/json")
                    .setBody("""
                            {"id":"remote-demo","name":"Remote demo","version":"1",
                             "values":{"backend.baseUrl":"https://example.invalid"}}
                            """));
            server.enqueue(new MockResponse().setResponseCode(304));
            server.enqueue(new MockResponse().setHeader("Content-Type", "application/json")
                    .setBody("""
                            {"id":"remote-demo","name":"Remote demo","version":"2",
                             "values":{"backend.baseUrl":"https://example.invalid"}}
                            """));
            server.start();

            Files.writeString(tempDir.resolve("sources.json"), """
                    {
                      "schemaVersion": 1,
                      "sources": [{
                        "id": "test", "name": "Test source", "url": "%s",
                        "enabled": true, "autoUpdate": true, "intervalMinutes": 360
                      }]
                    }
                    """.formatted(server.url("/index.json")));

            PresetStore store = new PresetStore(tempDir);
            Http http = new Http(new Http.Settings(5000, 5000, "system", "", "system", null, ""));
            store.refresh(http, true);
            store.refresh(http, true);

            PresetStore.LoadResult loaded = store.loadAll(false);
            assertTrue(loaded.errors().isEmpty(), () -> String.join("; ", loaded.errors()));
            assertTrue(loaded.presets().stream().anyMatch(preset -> preset.id().equals("remote-demo")
                    && preset.version().equals("2")));
        } finally {
            server.shutdown();
        }
    }

    @Test
    void downloadsIndexAndRelativePreset() throws Exception {
        MockWebServer server = new MockWebServer();
        try {
            server.enqueue(new MockResponse().setHeader("Content-Type", "application/json")
                    .setBody("{\"presets\":[\"preset.json\"]}"));
            server.enqueue(new MockResponse().setHeader("Content-Type", "application/json")
                    .setBody("""
                            {
                              "schemaVersion": 1,
                              "id": "remote-demo",
                              "name": "Remote demo",
                              "version": "3",
                              "values": {"backend.baseUrl": "https://example.invalid"}
                            }
                            """));
            server.start();

            Files.writeString(tempDir.resolve("sources.json"), """
                    {
                      "schemaVersion": 1,
                      "sources": [
                        {
                          "id": "test",
                          "name": "Test source",
                          "url": "%s",
                          "enabled": true,
                          "autoUpdate": true,
                          "intervalMinutes": 360
                        }
                      ]
                    }
                    """.formatted(server.url("/index.json")));

            PresetStore store = new PresetStore(tempDir);
            Http http = new Http(new Http.Settings(5000, 5000, "system", "", "system", null, ""));
            PresetStore.RefreshResult result = store.refresh(http, true);

            assertTrue(result.errors().isEmpty(), () -> String.join("; ", result.errors()));
            assertEquals(1, result.sourcesChecked());
            assertEquals(1, result.presetsUpdated());
            assertEquals(2, server.getRequestCount());
            assertEquals("/index.json", server.takeRequest().getPath());
            assertEquals("/preset.json", server.takeRequest().getPath());

            PresetStore.LoadResult loaded = store.loadAll(false);
            assertTrue(loaded.errors().isEmpty(), () -> String.join("; ", loaded.errors()));
            assertTrue(loaded.presets().stream().anyMatch(preset -> preset.id().equals("remote-demo")
                    && preset.remote() && preset.version().equals("3")));
        } finally {
            server.shutdown();
        }
    }
}
