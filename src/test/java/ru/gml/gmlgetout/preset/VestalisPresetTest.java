package ru.gml.gmlgetout.preset;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.gml.gmlgetout.packet.PacketRules;
import ru.gml.gmlgetout.packet.PacketSigner;
import ru.gml.gmlgetout.util.Json;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VestalisPresetTest {
    @TempDir
    Path tempDir;

    private Preset preset() {
        PresetStore.LoadResult loaded = new PresetStore(tempDir).loadAll(true);
        assertTrue(loaded.errors().isEmpty(), () -> String.join("; ", loaded.errors()));
        return loaded.presets().stream()
                .filter(candidate -> candidate.id().equals("vestalis-2026-12-18"))
                .findFirst().orElseThrow();
    }

    @Test
    void backendAndAuthlibValuesMatchTheCapture() {
        Preset preset = preset();
        assertEquals("Vestalis (18.12.2026)", preset.name());
        assertEquals("https://gmlfr.vestalis.xyz", preset.values().get("backend.baseUrl").getAsString());
        assertEquals("/api/v1/integrations/auth/signin",
                preset.values().get("auth.loginPath").getAsString());
        assertEquals("/api/v1/integrations/auth/checkToken",
                preset.values().get("auth.sessionPath").getAsString());
        assertFalse(preset.values().get("auth.autoRefresh").getAsBoolean());
        assertFalse(preset.values().get("auth.autoCreateGameSession").getAsBoolean());
        assertEquals("vestalis", preset.values().get("auth.hwidMode").getAsString());
        assertFalse(preset.values().get("authlib.requireGameSession").getAsBoolean());
        assertEquals("none", preset.values().get("authlib.skinSource").getAsString());
        assertTrue(preset.reset());
    }

    @Test
    void loginAndSessionPacketsMatchTheCapture() {
        Preset preset = preset();
        PacketRules rules = PacketRules.fromJson(preset.packets());
        assertTrue(rules.validate().isEmpty());
        assertTrue(rules.enabled());

        Map<String, String> vars = new LinkedHashMap<>();
        vars.put("login", "Kydasay");
        vars.put("password", "secret");
        vars.put("totp", "");
        vars.put("accessToken", "");
        JsonObject body = rules.loginBody(new JsonObject(), vars);
        assertEquals("", body.get("2FACode").getAsString());
        assertEquals("", body.get("accessToken").getAsString());
        assertEquals("Kydasay", body.get("login").getAsString());
        assertEquals("secret", body.get("password").getAsString());

        JsonObject response = Json.object("""
                {"data":{"uuid":"00e0b08e-779e-334c-98d5-3380adfe2d53","name":"Kydasay",
                "accessToken":"token-0","expiredDate":"2027-01-17T14:03:02.198978+03:00"},
                "status":"OK","statusCode":200}
                """);
        JsonObject mapped = rules.mapLoginResponse(response);
        assertEquals("token-0", mapped.get("accessToken").getAsString());
        assertEquals("2027-01-17T14:03:02.198978+03:00", mapped.get("expiresAt").getAsString());
        assertEquals("Kydasay", mapped.getAsJsonObject("player").get("login").getAsString());
        assertEquals("00e0b08e-779e-334c-98d5-3380adfe2d53",
                mapped.getAsJsonObject("player").get("userUuid").getAsString());

        assertTrue(rules.session().enabled());
        assertEquals("POST", rules.session().method());
        JsonObject sessionBody = rules.sessionBody(Map.of("accessToken", "token-0"));
        assertEquals("token-0", sessionBody.get("accessToken").getAsString());
        JsonObject mappedSession = rules.mapSessionResponse(Json.object("""
                {"data":{"uuid":"00e0b08e-779e-334c-98d5-3380adfe2d53","name":"Kydasay",
                "accessToken":"token-1","expiredDate":"2027-01-17T14:03:02.198978+03:00"},
                "status":"OK","statusCode":200}
                """));
        assertEquals("token-1", mappedSession.get("accessToken").getAsString());
        assertEquals("Kydasay", mappedSession.get("login").getAsString());
    }

    @Test
    void signatureUsesVestalisV3FormatAndKey() {
        PacketRules rules = PacketRules.fromJson(preset().packets());
        PacketRules.Signature signature = rules.signature();
        assertTrue(signature.enabled());
        assertEquals("hmac-sha256", signature.algorithm());
        assertEquals("hex", signature.encoding());
        assertEquals("unix_seconds", signature.timestampFormat());
        assertEquals("85b121adc22bd3e5a179efd9cbf9048aa2efcddafce2468d0df6ad77aaecb750", signature.salt());
        assertEquals("hex", signature.saltEncoding());
        assertEquals("X-Client-Signature", signature.header());
        assertEquals("{timestampSeconds}:{nonce}:{hwid}:Vestalis", signature.input());
        assertEquals("v3:{timestampSeconds}:{nonce}:{signature}", signature.value());
        assertTrue(signature.pathPatterns().isEmpty());

        String input = "1797591782:285cb12319e34b3380506a675faf1a05:test-hwid:Vestalis";
        byte[] key = java.util.HexFormat.of().parseHex(signature.salt());
        String digest = PacketSigner.signEncoded(signature.algorithm(), key, input, signature.encoding());
        assertEquals("dcf3105755280540d2cb9db05ce49e7ef04f055f29f8ee3083f3bdfe1aa9522d", digest);
        Map<String, String> vars = new LinkedHashMap<>();
        vars.put("timestampSeconds", "1797591782");
        vars.put("nonce", "285cb12319e34b3380506a675faf1a05");
        vars.put("hwid", "test-hwid");
        vars.put("signature", digest);
        assertEquals("v3:1797591782:285cb12319e34b3380506a675faf1a05:dcf3105755280540d2cb9db05ce49e7ef04f055f29f8ee3083f3bdfe1aa9522d",
                PacketRules.renderTemplate(signature.value(), vars, false));
    }
}
