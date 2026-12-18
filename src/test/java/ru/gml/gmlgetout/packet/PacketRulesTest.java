package ru.gml.gmlgetout.packet;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import ru.gml.gmlgetout.util.Json;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PacketRulesTest {
    @Test
    void hmacSha256KnownVector() {
        assertEquals("f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8",
                PacketSigner.sign("hmac-sha256", "key", "The quick brown fox jumps over the lazy dog"));
    }

    @Test
    void base64AndBase64UrlEncodingsAreDecodable() {
        String hex = PacketSigner.sign("sha256", "", "hello");
        String base64 = PacketSigner.signEncoded("sha256", "", "hello", "base64");
        String base64Url = PacketSigner.signEncoded("sha256", "", "hello", "base64url");
        assertNotEquals(hex, base64);
        assertEquals(hex, java.util.HexFormat.of().formatHex(java.util.Base64.getDecoder().decode(base64)));
        assertEquals(hex, java.util.HexFormat.of().formatHex(java.util.Base64.getUrlDecoder().decode(base64Url)));
    }

    @Test
    void newlineEscapesSupportLfAndCrLf() {
        assertEquals("a\nb", PacketSigner.normalizeNewlines("a\\nb"));
        assertEquals("a\r\nb", PacketSigner.normalizeNewlines("a\\r\\nb"));
    }

    @Test
    void loginTemplateAndSignatureAreApplied() {
        JsonObject root = Json.object("""
                {
                  "enabled": true,
                  "login": {
                    "bodyTemplate": "{\\"Login\\":\\"{login}\\",\\"Password\\":\\"{password}\\"}"
                  },
                  "signature": {
                    "enabled": true,
                    "algorithm": "hmac-sha256",
                    "salt": "server-salt",
                    "encoding": "hex",
                    "input": "{method}\\n{path}\\n{bodySha256}",
                    "header": "X-Client-Signature",
                    "value": "v1={signature}",
                    "timestampHeader": "X-Client-Timestamp",
                    "timestampFormat": "unix_millis",
                    "nonceHeader": "X-Client-Nonce"
                  },
                  "headers": {"X-Client-Method": "{method}"},
                  "query": {"client": "gml"}
                }
                """);
        PacketRules rules = PacketRules.fromJson(root);
        assertTrue(rules.validate().isEmpty());

        JsonObject nativeBody = Json.object("{\"Login\":\"alice\",\"Password\":\"secret\"}");
        Map<String, String> vars = new LinkedHashMap<>();
        vars.put("login", "alice");
        vars.put("password", "secret");
        JsonObject body = rules.loginBody(nativeBody, vars);
        assertEquals("alice", body.get("Login").getAsString());
        assertEquals("secret", body.get("Password").getAsString());

        URI uri = URI.create("https://example.invalid/api/v1/launcher/auth/login");
        byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
        Map<String, String> headers = new LinkedHashMap<>();
        PacketRules.Decoration decoration = rules.decorate("POST", uri, headers, bytes, "hwid-1");
        assertEquals("POST", decoration.headers().get("X-Client-Method"));
        assertTrue(decoration.headers().get("X-Client-Signature").startsWith("v1="));
        assertTrue(decoration.headers().containsKey("X-Client-Timestamp"));
        assertTrue(decoration.headers().containsKey("X-Client-Nonce"));
        assertEquals("client=gml", decoration.uri().getRawQuery());

        String expected = PacketSigner.sign("hmac-sha256", "server-salt",
                "POST\n/api/v1/launcher/auth/login\n" + PacketSigner.sha256Hex(bytes));
        assertEquals("v1=" + expected, decoration.headers().get("X-Client-Signature"));
    }

    @Test
    void signatureCanUseLoginFieldsFromTheBody() {
        PacketRules rules = PacketRules.fromJson(Json.object("""
                {
                  "signature": {
                    "enabled": true,
                    "algorithm": "hmac-sha256",
                    "salt": "s",
                    "input": "{login}\\n{password}",
                    "header": "X-Client-Signature"
                  }
                }
                """));
        byte[] body = "{\"Login\":\"alice\",\"Password\":\"secret\"}".getBytes(StandardCharsets.UTF_8);
        PacketRules.Decoration decoration = rules.decorate("POST",
                URI.create("https://example.invalid/api/v1/launcher/auth/login"), new LinkedHashMap<>(), body, "");
        assertEquals(PacketSigner.sign("hmac-sha256", "s", "alice\nsecret"),
                decoration.headers().get("X-Client-Signature"));
    }

    @Test
    void pathPatternsRestrictSignature() {
        JsonObject root = Json.object("""
                {
                  "signature": {
                    "enabled": true,
                    "salt": "s",
                    "input": "{method}\\n{path}",
                    "header": "X-Client-Signature",
                    "pathPatterns": ["/api/v1/**"]
                  }
                }
                """);
        PacketRules rules = PacketRules.fromJson(root);
        PacketRules.Decoration signed = rules.decorate("GET",
                URI.create("https://example.invalid/api/v1/launcher/auth/session"), new LinkedHashMap<>(), null, "");
        PacketRules.Decoration unsigned = rules.decorate("GET",
                URI.create("https://example.invalid/other"), new LinkedHashMap<>(), null, "");
        assertTrue(signed.headers().containsKey("X-Client-Signature"));
        assertFalse(unsigned.headers().containsKey("X-Client-Signature"));
    }

    @Test
    void sessionRequestSupportsCustomMethodBodyAndResponseMap() {
        PacketRules rules = PacketRules.fromJson(Json.object("""
                {
                  "enabled": true,
                  "session": {
                    "enabled": true,
                    "method": "POST",
                    "bodyTemplate": "{\\"accessToken\\":\\"{accessToken}\\"}",
                    "responseMap": {
                      "accessToken": "data.accessToken",
                      "expiresAt": "data.expiredDate",
                      "userUuid": "data.uuid",
                      "login": "data.name"
                    }
                  }
                }
                """));
        assertTrue(rules.validate().isEmpty());
        JsonObject body = rules.sessionBody(Map.of("accessToken", "token-0"));
        assertEquals("token-0", body.get("accessToken").getAsString());
        JsonObject mapped = rules.mapSessionResponse(Json.object("""
                {"data":{"accessToken":"token-1","expiredDate":"2027-01-17T14:03:02+03:00",
                "uuid":"00e0b08e-779e-334c-98d5-3380adfe2d53","name":"Kydasay"}}
                """));
        assertEquals("token-1", mapped.get("accessToken").getAsString());
        assertEquals("2027-01-17T14:03:02+03:00", mapped.get("expiresAt").getAsString());
        assertEquals("00e0b08e-779e-334c-98d5-3380adfe2d53", mapped.get("userUuid").getAsString());
        assertEquals("Kydasay", mapped.get("login").getAsString());
    }

    @Test
    void responseMappingSupportsNestedPaths() {
        JsonObject root = Json.object("""
                {
                  "login": {
                    "responseMap": {
                      "accessToken": "data.token",
                      "sessionId": "data.session.id",
                      "player.login": "data.user.name",
                      "player.userUuid": "data.user.uuid"
                    }
                  }
                }
                """);
        PacketRules rules = PacketRules.fromJson(root);
        JsonObject raw = Json.object("""
                {"data":{"token":"abc","session":{"id":"sid-1"},
                "user":{"name":"alice","uuid":"uuid-1"}}}
                """);
        JsonObject mapped = rules.mapLoginResponse(raw);
        assertEquals("abc", mapped.get("accessToken").getAsString());
        assertEquals("sid-1", mapped.get("sessionId").getAsString());
        assertEquals("alice", mapped.getAsJsonObject("player").get("login").getAsString());
        assertEquals("uuid-1", mapped.getAsJsonObject("player").get("userUuid").getAsString());
    }

    @Test
    void invalidTemplateIsReported() {
        PacketRules rules = PacketRules.fromJson(Json.object("""
                {"login":{"bodyTemplate":"{ this is not json"}}
                """));
        assertFalse(rules.validate().isEmpty());
        assertThrows(IllegalArgumentException.class,
                () -> rules.loginBody(new JsonObject(), Map.of("login", "a")));
    }

    @Test
    void globMatchesDoubleStar() {
        assertTrue(PacketRules.globMatches("/api/**", "/api/v1/launcher/auth/login"));
        assertTrue(PacketRules.globMatches("**/auth/login", "/api/v1/launcher/auth/login"));
        assertFalse(PacketRules.globMatches("/api/*", "/api/v1/launcher"));
    }
}
