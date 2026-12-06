package ru.gml.gmlbridge.api;

import org.junit.jupiter.api.Test;
import ru.gml.gmlbridge.util.Platform;

import java.net.URI;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class GmlEndpointsTest {
    private static GmlEndpoints endpoints() {
        return new GmlEndpoints(new GmlEndpoints.Settings(
                "https://gml.example/",
                "/api/v1/launcher",
                "/api/v2/launcher",
                8,
                "stable",
                "0.0.3.109",
                "GMLBridge/Test",
                "win-x64",
                "/api/v1/launcher/auth/login",
                "/api/v1/launcher/auth/session",
                "/api/v1/launcher/auth/refresh/challenge",
                "/api/v1/launcher/auth/refresh/verify",
                "/api/v1/launcher/auth/proof/challenge",
                "/api/v1/launcher/auth/game-session",
                "/api/v1/launcher/runtime/heartbeat",
                "/api/v1/launcher/auth/logout",
                "/api/v1/launcher/auth/devices",
                "{baseUrl}/api/v1/integrations/authlib/minecraft",
                "/api/v2/launcher/profile/media/skin/{uuid}",
                "/api/v2/launcher/profile/media/cape/{uuid}",
                Map.of("X-Test", "yes"),
                Map.of("client", "gmlbridge")
        ));
    }

    @Test
    void buildsAbsoluteUrlsAndEncodesSegments() {
        GmlEndpoints endpoints = endpoints();
        assertEquals(URI.create("https://gml.example/api/v1/launcher/auth/login?client=gmlbridge"),
                endpoints.login());
        assertEquals(URI.create("https://gml.example/api/v2/launcher/profiles/my%20profile/manifest?client=gmlbridge"),
                endpoints.manifest("my profile"));
        assertEquals(URI.create("https://gml.example/api/v1/integrations/authlib/minecraft/sessionserver/session/minecraft/join"),
                endpoints.authlibUpstream("/sessionserver/session/minecraft/join"));
    }

    @Test
    void headersFollowTheContract() {
        Map<String, String> headers = endpoints().headers(true, "token", "hwid");
        assertEquals("Bearer token", headers.get("Authorization"));
        assertEquals("hwid", headers.get("X-HWID"));
        assertEquals("8", headers.get("X-GML-Launcher-Revision"));
        assertEquals("stable", headers.get("X-GML-Launcher-Channel"));
        assertEquals("win-x64", headers.get("X-GML-Launcher-Rid"));
        assertEquals("GMLBridge/Test", headers.get("User-Agent"));
        assertEquals("yes", headers.get("X-Test"));
    }

    @Test
    void customQueryParamsAreAddedOnce() {
        GmlEndpoints endpoints = endpoints();
        URI uri = endpoints.withQuery(URI.create("https://gml.example/test?client=existing"), Map.of("x", "1"));
        assertTrue(uri.toString().contains("client=existing"));
        assertTrue(uri.toString().contains("x=1"));
    }

    @Test
    void mediaTemplateIsExpandedAndEncoded() {
        URI skin = endpoints().skin("1234-5678", "my profile", "name");
        assertEquals("https://gml.example/api/v2/launcher/profile/media/skin/1234-5678?client=gmlbridge",
                skin.toString());
    }

    @Test
    void platformRidsMatchTheContract() {
        assertEquals("win-x64", Platform.WINDOWS_X64.rid());
        assertEquals("linux-x64", Platform.LINUX_X64.rid());
        assertEquals("osx-x64", Platform.MACOS_X64.rid());
        assertEquals("osx-arm64", Platform.MACOS_ARM64.rid());
    }
}
