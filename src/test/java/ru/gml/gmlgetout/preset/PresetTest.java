package ru.gml.gmlgetout.preset;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import ru.gml.gmlgetout.util.Json;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PresetTest {
    @Test
    void parsesValuesPreset() {
        Preset preset = Preset.parse(Json.object("""
                {
                  "schemaVersion": 1,
                  "id": "My Server!",
                  "name": "My server",
                  "version": "2",
                  "values": {"backend.baseUrl": "https://example.invalid"}
                }
                """), "fallback", false, false, "local", "", null);
        assertEquals("my-server", preset.id());
        assertEquals("2", preset.version());
        assertEquals("https://example.invalid", preset.values().get("backend.baseUrl").getAsString());
        assertFalse(preset.hasPackets());
        assertTrue(preset.reset());
    }

    @Test
    void allowsPacketOnlyPreset() {
        Preset preset = Preset.parse(Json.object("""
                {
                  "id": "packet-only",
                  "reset": false,
                  "packets": {"enabled": true, "signature": {"enabled": false}}
                }
                """), "fallback", false, false, "local", "", null);
        assertTrue(preset.values().isEmpty());
        assertTrue(preset.hasPackets());
        assertFalse(preset.reset());
    }

    @Test
    void rejectsEmptyPreset() {
        assertThrows(IllegalArgumentException.class,
                () -> Preset.parse(Json.object("{\"id\":\"empty\"}"), "x", false, false, "local", "", null));
    }

    @Test
    void redactsSaltWhenSecretsExcluded() {
        Preset preset = Preset.parse(Json.object("""
                {
                  "id": "signed",
                  "values": {"backend.baseUrl": "https://example.invalid"},
                  "packets": {"signature": {"enabled": true, "salt": "top-secret"}}
                }
                """), "fallback", false, false, "local", "", null);
        JsonObject redacted = preset.toJson(false);
        assertEquals("", redacted.getAsJsonObject("packets").getAsJsonObject("signature").get("salt").getAsString());
        JsonObject full = preset.toJson(true);
        assertEquals("top-secret", full.getAsJsonObject("packets").getAsJsonObject("signature")
                .get("salt").getAsString());
    }

    @Test
    void githubBlobUrlIsNormalized() {
        assertEquals("https://raw.githubusercontent.com/Owner/Repo/main/presets/index.json",
                PresetStore.normalizeUrl("https://github.com/Owner/Repo/blob/main/presets/index.json"));
        assertEquals("https://raw.githubusercontent.com/Owner/Repo/main/presets/index.json",
                PresetStore.normalizeUrl("github.com/Owner/Repo/blob/main/presets/index.json"));
        assertEquals("", PresetStore.normalizeUrl("ftp://example.invalid/x"));
    }

    @Test
    void sanitizesId() {
        assertEquals("my-preset_1.2", Preset.sanitizeId(" My Preset_1.2 "));
        assertEquals("", Preset.sanitizeId("!!!"));
    }

    @Test
    void sourceTextHasLayer() {
        Preset preset = Preset.parse(Json.object("""
                {"id":"x","values":{"backend.baseUrl":"https://example.invalid"}}
                """), "x", false, true, "GitHub", "https://example.invalid/x.json", null);
        assertNotNull(preset.sourceText());
        assertTrue(preset.sourceText().contains("GitHub"));
        assertTrue(preset.remote());
    }
}
