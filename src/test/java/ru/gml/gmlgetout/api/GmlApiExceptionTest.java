package ru.gml.gmlgetout.api;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GmlApiExceptionTest {
    @Test
    void innerStatusCodeIsUsedForVestalisErrorEnvelopes() {
        GmlApiException error = GmlApiException.fromResponse(400,
                "{\"status\":\"Unauthorized\",\"statusCode\":401,\"message\":\"Invalid token\",\"errors\":[]}",
                Map.of());
        assertEquals(401, error.statusCode());
        assertEquals("Unauthorized", error.errorCode());
        assertEquals("Invalid token", error.getMessage());
        assertTrue(error.unauthorized());
    }

    @Test
    void httpStatusIsKeptWhenBodyHasNoErrorStatus() {
        GmlApiException error = GmlApiException.fromResponse(503, "upstream unavailable", Map.of());
        assertEquals(503, error.statusCode());
        assertFalse(error.unauthorized());
        assertEquals("GML request failed with HTTP 503", error.getMessage());
    }
}
