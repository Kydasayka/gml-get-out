package ru.gml.gmlgetout.util;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class RedactorTest {
    @Test
    void headersAreMaskedCaseInsensitively() {
        Map<String, String> masked = Redactor.headers(Map.of(
                "Authorization", "Bearer secret-token",
                "X-HWID", "machine-id",
                "X-GML-Machine-Proof-Signature", "signature",
                "Accept", "application/json"));
        assertEquals("***", masked.get("Authorization"));
        assertEquals("***", masked.get("X-HWID"));
        assertEquals("***", masked.get("X-GML-Machine-Proof-Signature"));
        assertEquals("application/json", masked.get("Accept"));
    }

    @Test
    void jsonSecretsAreMasked() {
        String json = "{\"password\":\"p@ss\",\"accessToken\":\"abc\",\"refreshCredential\":\"ref\","
                + "\"ProofPublicKey\":\"pub\",\"ok\":\"visible\"}";
        String redacted = Redactor.json(json);
        assertFalse(redacted.contains("p@ss"));
        assertFalse(redacted.contains("\"accessToken\":\"abc\""));
        assertFalse(redacted.contains("\"refreshCredential\":\"ref\""));
        assertFalse(redacted.contains("\"ProofPublicKey\":\"pub\""));
        assertTrue(redacted.contains("visible"));
        assertTrue(redacted.contains("***"));
    }

    @Test
    void bearerAndQuerySecretsAreMasked() {
        String text = "Authorization: Bearer abc.def.ghi\nhttps://host/path?token=secret&x=1";
        String redacted = Redactor.text(text);
        assertFalse(redacted.contains("abc.def.ghi"));
        assertFalse(redacted.contains("secret"));
        assertTrue(redacted.contains("x=1"));
    }

    @Test
    void vestalisUserAccessTokenIsMasked() {
        String json = "{\"userAccessToken\":\"secret-profile-token\",\"userName\":\"Kydasay\",\"osType\":\"3\"}";
        String redacted = Redactor.json(json);
        assertFalse(redacted.contains("secret-profile-token"));
        assertTrue(redacted.contains("\"userAccessToken\":\"***\""));
        assertTrue(redacted.contains("Kydasay"));
        String curl = Redactor.bytes(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertFalse(curl.contains("secret-profile-token"));
    }

    @Test
    void curlOutputNeverContainsAuthorizationValue() {
        var request = new Http.Request("GET", java.net.URI.create("https://host/path?token=abc"),
                Map.of("Authorization", "Bearer topsecret", "X-HWID", "wid"), null, java.time.Duration.ofSeconds(1));
        var log = new ru.gml.gmlgetout.api.RequestLog();
        log.add(request, 0, 200, 5, 0, Map.of(), null, null);
        String curl = log.entries().get(0).curl();
        assertFalse(curl.contains("topsecret"));
        assertFalse(curl.contains("wid"));
        assertTrue(curl.contains("Authorization: ***"));
        assertTrue(curl.contains("token=***"));
    }
}
