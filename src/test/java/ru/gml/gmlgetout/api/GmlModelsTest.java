package ru.gml.gmlgetout.api;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Real GML backends use objects (not strings) in mediaOrigins; parsing must remain tolerant. */
class GmlModelsTest {
    @Test
    void catalogParsesMediaOriginObjects() {
        String json = """
                {"profiles":[{"profileSlug":"demo","mediaOrigins":[
                  {"origin":"https://cdn.example","kind":"artwork"},
                  "https://legacy.example"
                ]}]}
                """;
        GmlModels.CatalogPayload payload = ru.gml.gmlgetout.util.Json.COMPACT
                .fromJson(json, GmlModels.CatalogPayload.class);
        assertEquals("demo", payload.profiles.get(0).profileSlug);
        assertEquals(2, payload.profiles.get(0).mediaOrigins.size());
        assertTrue(payload.profiles.get(0).mediaOrigins.get(0).isJsonObject());
        assertTrue(payload.profiles.get(0).mediaOrigins.get(1).isJsonPrimitive());
    }

    @Test
    void manifestParsesMediaOriginObjects() {
        String json = """
                {"manifestId":"b3:test","mediaOrigins":[{"origin":"https://cdn.example"}]}
                """;
        GmlModels.ManifestPayload payload = ru.gml.gmlgetout.util.Json.COMPACT
                .fromJson(json, GmlModels.ManifestPayload.class);
        assertEquals("b3:test", payload.manifestId);
        assertTrue(payload.mediaOrigins.get(0).isJsonObject());
    }
}
