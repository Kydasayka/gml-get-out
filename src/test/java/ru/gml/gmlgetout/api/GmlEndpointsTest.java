package ru.gml.gmlgetout.api;

import org.junit.jupiter.api.Test;
import ru.gml.gmlgetout.util.Platform;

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
                "GMLGetOut/Test",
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
                Map.of("client", "gmlgetout")
        ));
    }

    @Test
    void buildsAbsoluteUrlsAndEncodesSegments() {
        GmlEndpoints endpoints = endpoints();
        assertEquals(URI.create("https://gml.example/api/v1/launcher/auth/login?client=gmlgetout"),
                endpoints.login());
        assertEquals(URI.create("https://gml.example/api/v2/launcher/profiles/my%20profile/manifest?client=gmlgetout"),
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
        assertEquals("GMLGetOut/Test", headers.get("User-Agent"));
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
        assertEquals("https://gml.example/api/v2/launcher/profile/media/skin/1234-5678?client=gmlgetout",
                skin.toString());
    }

    @Test
    void platformRidsMatchTheContract() {
        assertEquals("win-x64", Platform.WINDOWS_X64.rid());
        assertEquals("linux-x64", Platform.LINUX_X64.rid());
        assertEquals("osx-x64", Platform.MACOS_X64.rid());
        assertEquals("osx-arm64", Platform.MACOS_ARM64.rid());
    }

    @Test
    void vestalisCatalogEndpointsAndFileTemplate() {
        GmlEndpoints endpoints = new GmlEndpoints(new GmlEndpoints.Settings(
                "https://vestalis.example", "/api/v1", "/api/v1", 8, "stable", "2026.12.4",
                "Vestalis-Launcher-Rust/2026.12.4", "win-x64",
                "/api/v1/integrations/auth/signin", "/api/v1/integrations/auth/checkToken",
                "/refresh/challenge", "/refresh/verify", "/proof/challenge", "/game-session", "/heartbeat",
                "/logout", "/devices", "{baseUrl}/api/v1/integrations/authlib/minecraft",
                "/api/v1/media/skin/{uuid}", "/api/v1/media/cape/{uuid}", Map.of(), Map.of(),
                "vestalis", "/api/v1/profiles", "/api/v1/profiles/info", "/api/v1/file/{sourceId}"));
        assertTrue(endpoints.vestalisCatalog());
        assertEquals(URI.create("https://vestalis.example/api/v1/profiles"), endpoints.profileList());
        assertEquals(URI.create("https://vestalis.example/api/v1/profiles/info"), endpoints.profileInfo());
        assertEquals(URI.create("https://vestalis.example/api/v1/file/a9993e3647"),
                endpoints.file("Aeronautics", "a9993e3647", "unused"));
        assertEquals(URI.create("https://vestalis.example/api/v1/file/src%20id"),
                endpoints.profileFile("src id"));
        assertFalse(endpoints().vestalisCatalog());
        assertEquals(URI.create("https://gml.example/api/v2/launcher/profiles/demo/files/src?client=gmlgetout"),
                endpoints().file("demo", "src", null));
    }
}
