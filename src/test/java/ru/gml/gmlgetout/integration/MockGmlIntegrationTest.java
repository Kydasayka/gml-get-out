package ru.gml.gmlgetout.integration;

import com.google.gson.JsonObject;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.gml.gmlgetout.api.GmlApiClient;
import ru.gml.gmlgetout.api.GmlEndpoints;
import ru.gml.gmlgetout.api.GmlModels;
import ru.gml.gmlgetout.api.RequestLog;
import ru.gml.gmlgetout.pack.DownloadRequest;
import ru.gml.gmlgetout.pack.ManifestService;
import ru.gml.gmlgetout.pack.ManifestView;
import ru.gml.gmlgetout.pack.PackDownloadService;
import ru.gml.gmlgetout.util.CancellationToken;
import ru.gml.gmlgetout.util.HashVerifier;
import ru.gml.gmlgetout.util.Http;
import ru.gml.gmlgetout.util.Json;
import ru.gml.gmlgetout.util.Platform;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.*;

class MockGmlIntegrationTest {
    private MockWebServer server;
    private Path temp;

    @BeforeEach
    void setUp() throws Exception {
        server = new MockWebServer();
        server.start();
        temp = Files.createTempDirectory("gmlgetout-it");
    }

    @AfterEach
    void tearDown() throws Exception {
        server.shutdown();
        ru.gml.gmlgetout.util.IO.deleteRecursively(temp);
    }

    @Test
    void loginCatalogManifestFileAndZip() throws Exception {
        GmlEndpoints endpoints = endpoints();
        GmlApiClient api = api(endpoints);
        MockResponse login = new MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json")
                .setBody("{\"accessToken\":\"token-1\",\"expiresAt\":\"2099-01-01T00:00:00Z\","
                        + "\"player\":{\"login\":\"demo\"},\"sessionId\":\"s1\"}");
        server.enqueue(login);

        JsonObject loginBody = new JsonObject();
        loginBody.addProperty("Login", "demo");
        loginBody.addProperty("Password", "secret");
        GmlModels.LoginResponse response = api.<GmlModels.LoginResponse>post(endpoints.login(), loginBody,
                GmlModels.LoginResponse.class, false, CancellationToken.none()).join();
        assertEquals("token-1", response.accessToken);
        RecordedRequest loginRequest = server.takeRequest();
        assertEquals("/api/auth/login?client=test", loginRequest.getPath());
        assertTrue(loginRequest.getBody().readUtf8().contains("\"Login\":\"demo\""));

        byte[] fileBytes = "hello-mod".getBytes(StandardCharsets.UTF_8);
        String fileHash = HashVerifier.blake3().hex(fileBytes);

        GmlModels.ProfileEntry profile = new GmlModels.ProfileEntry();
        profile.profileSlug = "demo";
        profile.displayName = "Demo";
        profile.enabled = true;
        GmlModels.CatalogPayload catalog = new GmlModels.CatalogPayload();
        catalog.profiles = java.util.List.of(profile);
        catalog.expiresAt = "2099-01-01T00:00:00Z";
        server.enqueue(json(envelope(catalog, "gml.launcher.profile-catalog.v2")));

        GmlModels.ManifestPayload manifest = new GmlModels.ManifestPayload();
        manifest.manifestId = "b3:demo";
        manifest.revision = "1";
        manifest.profileSlug = "demo";
        manifest.profileName = "Demo";
        manifest.expiresAt = "2099-01-01T00:00:00Z";
        GmlModels.ManifestFile file = new GmlModels.ManifestFile();
        file.path = "data/profiles/demo/mods/a.jar";
        file.size = fileBytes.length;
        file.hash = fileHash;
        file.hashAlgorithm = "blake3-256";
        file.policy = "required";
        file.sourceId = "src1";
        manifest.files = java.util.List.of(file);
        server.enqueue(json(envelope(manifest, "gml.launcher.profile-manifest.v2")));
        server.enqueue(new MockResponse().setResponseCode(200).setHeader("Content-Type", "application/java-archive")
                .setBody(new okio.Buffer().write(fileBytes)));

        ManifestService manifests = new ManifestService(api, temp.resolve("cache"), false, 60);
        var loadedCatalog = manifests.catalog(true, CancellationToken.none()).join();
        assertEquals("demo", loadedCatalog.value().profiles.get(0).profileSlug);
        var loadedManifest = manifests.manifest("demo", true, CancellationToken.none()).join();
        assertEquals("b3:demo", loadedManifest.value().manifestId);
        ManifestView view = new ManifestView(profile, loadedManifest.value(), Platform.WINDOWS_X64);

        Path downloadRoot = temp.resolve("downloads");
        Path gameDir = temp.resolve("game");
        Files.createDirectories(gameDir);
        DownloadRequest request = new DownloadRequest(view, downloadRoot);
        request.gameDir = gameDir;
        request.platform = Platform.WINDOWS_X64;
        request.mode = ru.gml.gmlgetout.pack.DownloadMode.MODS_ONLY;
        request.stripProfilePrefix = true;
        request.concurrency = 1;
        request.zipEnabled = true;
        request.deleteStagingAfterZip = true;
        request.openFolderAfterFinish = false;
        request.verifyHashes = true;
        request.zipKeepManifest = true;
        request.zipKeepReport = true;
        request.zipKeepReadme = true;

        PackDownloadService service = new PackDownloadService(api, new ru.gml.gmlgetout.pack.LocalPackScanner());
        var result = service.download(request, CancellationToken.none(), progress -> {
        }).join();
        assertTrue(result.success(), String.valueOf(result.errors()));
        assertNotNull(result.zipPath());
        assertTrue(Files.isRegularFile(result.zipPath()));
        try (ZipFile zip = new ZipFile(result.zipPath().toFile())) {
            assertNotNull(zip.getEntry("mods/a.jar"));
            assertNotNull(zip.getEntry("manifest.json"));
        }
        assertTrue(Files.exists(result.stagingDir()));
        try (var children = Files.list(result.stagingDir())) {
            assertEquals(0, children.count(), "staging should be cleaned after ZIP");
        }
        RecordedRequest catalogRequest = server.takeRequest();
        RecordedRequest manifestRequest = server.takeRequest();
        RecordedRequest fileRequest = server.takeRequest();
        assertEquals("Bearer token-1", catalogRequest.getHeader("Authorization"));
        assertEquals("hwid-1", catalogRequest.getHeader("X-HWID"));
        assertEquals("Bearer token-1", fileRequest.getHeader("Authorization"));
        assertTrue(fileRequest.getPath().startsWith("/api/profiles/demo/files/src1"));
    }

    @Test
    void vestalisCatalogProfileInfoAndSha1Download() throws Exception {
        GmlEndpoints endpoints = vestalisEndpoints();
        GmlApiClient api = api(endpoints);
        byte[] modBytes = "vestalis-mod".getBytes(StandardCharsets.UTF_8);
        String modHash = HashVerifier.sha1().hex(modBytes);
        String configHash = HashVerifier.sha1().hex("config".getBytes(StandardCharsets.UTF_8));
        byte[] serverDatBytes = serversDat("keks.vestalis.xyz:25570");
        String serverDatHash = HashVerifier.sha1().hex(serverDatBytes);

        JsonObject profileSummary = new JsonObject();
        profileSummary.addProperty("name", "Aeronautics");
        profileSummary.addProperty("displayName", "All of Create Aeronautics");
        profileSummary.addProperty("description", "Create + Aeronautics");
        profileSummary.addProperty("gameVersion", "1.21.1");
        profileSummary.addProperty("launchVersion", "neoforge-21.1.268");
        profileSummary.addProperty("isEnabled", true);
        profileSummary.addProperty("recommendedRam", 6144);
        com.google.gson.JsonArray profiles = new com.google.gson.JsonArray();
        profiles.add(profileSummary);
        JsonObject catalogEnvelope = new JsonObject();
        catalogEnvelope.add("data", profiles);
        catalogEnvelope.addProperty("status", "OK");
        catalogEnvelope.addProperty("statusCode", 200);
        catalogEnvelope.add("errors", new com.google.gson.JsonArray());
        server.enqueue(json(Json.COMPACT.toJson(catalogEnvelope)));

        JsonObject profileInfo = new JsonObject();
        profileInfo.addProperty("profileName", "Aeronautics");
        profileInfo.addProperty("displayName", "All of Create Aeronautics");
        profileInfo.addProperty("minecraftVersion", "1.21.1");
        profileInfo.addProperty("clientVersion", "1.21.1");
        profileInfo.addProperty("launchVersion", "neoforge-21.1.268");
        profileInfo.addProperty("releativePath", "game data/Aeronautics");
        profileInfo.addProperty("arguments", "--accessToken secret-drive-token");
        profileInfo.addProperty("recommendedRam", 6144);
        profileInfo.addProperty("isEnabled", false);
        com.google.gson.JsonArray files = new com.google.gson.JsonArray();
        JsonObject configFile = new JsonObject();
        configFile.addProperty("name", "a.toml");
        configFile.addProperty("directory", "/game data/Aeronautics/config/a.toml");
        configFile.addProperty("size", 6);
        configFile.addProperty("hash", configHash);
        files.add(configFile);
        JsonObject modFile = new JsonObject();
        modFile.addProperty("name", "a.jar");
        modFile.addProperty("directory", "/game data/Aeronautics/mods/a.jar");
        modFile.addProperty("size", modBytes.length);
        modFile.addProperty("hash", modHash);
        files.add(modFile);
        JsonObject sharedFile = new JsonObject();
        sharedFile.addProperty("name", "obj");
        sharedFile.addProperty("directory", "/shared data/assets/objects/aa/obj");
        sharedFile.addProperty("size", 3);
        sharedFile.addProperty("hash", configHash);
        files.add(sharedFile);
        JsonObject serverDatFile = new JsonObject();
        serverDatFile.addProperty("name", "servers.dat");
        serverDatFile.addProperty("directory", "/game data/Aeronautics/servers.dat");
        serverDatFile.addProperty("size", serverDatBytes.length);
        serverDatFile.addProperty("hash", serverDatHash);
        files.add(serverDatFile);
        profileInfo.add("files", files);
        JsonObject infoEnvelope = new JsonObject();
        infoEnvelope.add("data", profileInfo);
        infoEnvelope.addProperty("status", "OK");
        infoEnvelope.addProperty("statusCode", 200);
        infoEnvelope.add("errors", new com.google.gson.JsonArray());
        server.enqueue(json(Json.COMPACT.toJson(infoEnvelope)));
        server.enqueue(new MockResponse().setResponseCode(200)
                .setHeader("Content-Type", "application/octet-stream")
                .setBody(new okio.Buffer().write(serverDatBytes)));
        server.enqueue(new MockResponse().setResponseCode(200)
                .setHeader("Content-Type", "application/octet-stream")
                .setBody(new okio.Buffer().write(modBytes)));

        ManifestService manifests = new ManifestService(api, temp.resolve("vcache"), false, 60,
                new ManifestService.ProfileInfoOptions("3", "64", 8192, 900, 600, false));
        GmlModels.CatalogPayload catalog = manifests.catalog(true, CancellationToken.none()).join().value();
        assertEquals(1, catalog.profiles.size());
        GmlModels.ProfileEntry profile = catalog.profiles.get(0);
        assertEquals("Aeronautics", profile.profileSlug);
        assertEquals("All of Create Aeronautics", profile.displayName);
        assertTrue(profile.enabled);
        assertEquals("neoforge", profile.loader);
        assertEquals("21.1.268", profile.loaderVersion);

        GmlModels.ManifestPayload manifest = manifests.manifest("Aeronautics", true, CancellationToken.none())
                .join().value();
        assertTrue(manifest.manifestId.startsWith("vestalis-Aeronautics-"));
        assertEquals(3, manifest.files.size());
        assertEquals("data/profiles/Aeronautics/config/a.toml", manifest.files.get(0).path);
        assertEquals("data/profiles/Aeronautics/mods/a.jar", manifest.files.get(1).path);
        assertEquals("data/profiles/Aeronautics/servers.dat", manifest.files.get(2).path);
        assertEquals("sha-1", manifest.files.get(1).hashAlgorithm);
        assertEquals(modHash, manifest.files.get(1).sourceId);
        String serialized = Json.PRETTY.toJson(manifest);
        assertFalse(serialized.contains("secret-drive-token"));
        assertFalse(serialized.contains("arguments"));
        assertFalse(serialized.contains("shared data"));

        ManifestView view = new ManifestView(profile, manifest, Platform.WINDOWS_X64);
        assertEquals("mods/a.jar", view.localPath(manifest.files.get(1).path));
        assertEquals("keks.vestalis.xyz:25570", view.serverAddress());
        assertEquals(1, view.modsOnlyFiles().size());
        Path downloadRoot = temp.resolve("vdownloads");
        Path gameDir = temp.resolve("vgame");
        Files.createDirectories(gameDir);
        DownloadRequest request = new DownloadRequest(view, downloadRoot);
        request.gameDir = gameDir;
        request.platform = Platform.WINDOWS_X64;
        request.mode = ru.gml.gmlgetout.pack.DownloadMode.MODS_ONLY;
        request.verifyHashes = true;
        request.concurrency = 1;
        request.zipEnabled = false;
        request.openFolderAfterFinish = false;
        PackDownloadService service = new PackDownloadService(api, new ru.gml.gmlgetout.pack.LocalPackScanner());
        var result = service.download(request, CancellationToken.none(), progress -> {
        }).join();
        assertTrue(result.success(), String.valueOf(result.errors()));
        assertEquals(new String(modBytes, StandardCharsets.UTF_8),
                Files.readString(result.stagingDir().resolve("mods/a.jar"), StandardCharsets.UTF_8));
        assertFalse(Files.exists(result.stagingDir().resolve("config/a.toml")));

        RecordedRequest catalogRequest = server.takeRequest();
        RecordedRequest infoRequest = server.takeRequest();
        RecordedRequest serverDatRequest = server.takeRequest();
        RecordedRequest fileRequest = server.takeRequest();
        assertEquals("GET", catalogRequest.getMethod());
        assertEquals("/api/v1/profiles", catalogRequest.getPath());
        assertEquals("Bearer token-1", catalogRequest.getHeader("Authorization"));
        assertEquals("hwid-1", catalogRequest.getHeader("X-HWID"));
        assertEquals("GET", serverDatRequest.getMethod());
        assertEquals("/api/v1/file/" + serverDatHash, serverDatRequest.getPath());

        assertEquals("POST", infoRequest.getMethod());
        assertEquals("/api/v1/profiles/info", infoRequest.getPath());
        assertEquals("token-1", infoRequest.getHeader("Authorization"),
                "Vestalis /profiles/info expects the raw token without Bearer");
        assertEquals("hwid-1", infoRequest.getHeader("X-HWID"));
        JsonObject infoBody = Json.object(infoRequest.getBody().readUtf8());
        assertEquals("demo", infoBody.get("userName").getAsString());
        assertEquals("uuid-1", infoBody.get("userUuid").getAsString());
        assertEquals("Aeronautics", infoBody.get("profileName").getAsString());
        assertEquals("token-1", infoBody.get("userAccessToken").getAsString());
        assertEquals("3", infoBody.get("osType").getAsString());
        assertEquals("64", infoBody.get("osArchitecture").getAsString());
        assertEquals(8192, infoBody.get("ramSize").getAsInt());
        assertEquals(900, infoBody.get("windowWidth").getAsInt());
        assertEquals(600, infoBody.get("windowHeight").getAsInt());
        assertFalse(infoBody.get("isFullScreen").getAsBoolean());

        assertEquals("GET", fileRequest.getMethod());
        assertEquals("/api/v1/file/" + modHash, fileRequest.getPath());
    }

    @Test
    void retryAfter429IsRetried() {
        GmlEndpoints endpoints = endpoints();
        GmlApiClient api = api(endpoints);
        server.enqueue(new MockResponse().setResponseCode(429).setHeader("Retry-After", "0"));
        server.enqueue(new MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json")
                .setBody("{\"ok\":true}"));
        JsonObject result = api.getJson(endpoints.session(), true, CancellationToken.none()).join();
        assertTrue(result.get("ok").getAsBoolean());
        assertEquals(2, server.getRequestCount());
    }

    @Test
    void cancellingADownloadLeavesNoZip() throws Exception {
        GmlEndpoints endpoints = endpoints();
        GmlApiClient api = api(endpoints);
        GmlModels.ProfileEntry profile = new GmlModels.ProfileEntry();
        profile.profileSlug = "demo";
        profile.displayName = "Demo";
        GmlModels.CatalogPayload catalog = new GmlModels.CatalogPayload();
        catalog.profiles = java.util.List.of(profile);
        catalog.expiresAt = "2099-01-01T00:00:00Z";
        server.enqueue(json(envelope(catalog, "gml.launcher.profile-catalog.v2")));

        byte[] bytes = new byte[2 * 1024 * 1024];
        java.util.Arrays.fill(bytes, (byte) 7);
        GmlModels.ManifestPayload manifest = new GmlModels.ManifestPayload();
        manifest.manifestId = "b3:cancel";
        manifest.revision = "1";
        manifest.profileSlug = "demo";
        manifest.profileName = "Demo";
        manifest.expiresAt = "2099-01-01T00:00:00Z";
        GmlModels.ManifestFile file = new GmlModels.ManifestFile();
        file.path = "data/profiles/demo/mods/big.jar";
        file.size = bytes.length;
        file.hash = HashVerifier.blake3().hex(bytes);
        file.hashAlgorithm = "blake3-256";
        file.policy = "required";
        file.sourceId = "big";
        manifest.files = java.util.List.of(file);
        server.enqueue(json(envelope(manifest, "gml.launcher.profile-manifest.v2")));
        server.enqueue(new MockResponse().setResponseCode(200)
                .setHeader("Content-Type", "application/java-archive")
                .setBodyDelay(2, java.util.concurrent.TimeUnit.SECONDS)
                .setBody(new okio.Buffer().write(bytes)));

        ManifestService manifests = new ManifestService(api, temp.resolve("cache2"), false, 60);
        manifests.catalog(true, CancellationToken.none()).join();
        var loaded = manifests.manifest("demo", true, CancellationToken.none()).join();
        ManifestView view = new ManifestView(profile, loaded.value(), Platform.WINDOWS_X64);
        Path gameDir = temp.resolve("game2");
        Files.createDirectories(gameDir);
        DownloadRequest request = new DownloadRequest(view, temp.resolve("downloads2"));
        request.gameDir = gameDir;
        request.concurrency = 1;
        request.mode = ru.gml.gmlgetout.pack.DownloadMode.MODS_ONLY;
        request.zipEnabled = true;
        request.openFolderAfterFinish = false;

        PackDownloadService service = new PackDownloadService(api, new ru.gml.gmlgetout.pack.LocalPackScanner());
        CancellationToken token = new CancellationToken();
        var future = service.download(request, token, progress -> {
        });
        Thread.sleep(300);
        token.cancel();
        var result = future.get(12, java.util.concurrent.TimeUnit.SECONDS);
        assertTrue(result.cancelled(), "download should report cancellation");
        assertFalse(Files.exists(request.zipPath()), "cancelled downloads must not create a ZIP");
    }

    private GmlEndpoints endpoints() {
        String base = server.url("").toString();
        if (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return new GmlEndpoints(new GmlEndpoints.Settings(
                base, "/api", "/api", 8, "stable", "0.0.3.109", "GMLGetOut/Test", "win-x64",
                "/api/auth/login", "/api/session", "/api/refresh/challenge", "/api/refresh/verify",
                "/api/proof/challenge", "/api/game-session", "/api/heartbeat", "/api/logout", "/api/devices",
                "{baseUrl}/authlib", "/api/skin/{uuid}", "/api/cape/{uuid}",
                Map.of("X-Test", "yes"), Map.of("client", "test")
        ));
    }

    private GmlEndpoints vestalisEndpoints() {
        String base = server.url("").toString();
        if (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return new GmlEndpoints(new GmlEndpoints.Settings(
                base, "/api/v1", "/api/v1", 8, "stable", "2026.12.4",
                "Vestalis-Launcher-Rust/2026.12.4 (OS: Windows 11 Pro; Arch: x86_64)", "win-x64",
                "/api/v1/integrations/auth/signin", "/api/v1/integrations/auth/checkToken",
                "/api/v1/launcher/auth/refresh/challenge", "/api/v1/launcher/auth/refresh/verify",
                "/api/v1/launcher/auth/proof/challenge", "/api/v1/launcher/auth/game-session",
                "/api/v1/launcher/runtime/heartbeat", "/api/v1/launcher/auth/logout", "/api/v1/launcher/auth/devices",
                "{baseUrl}/api/v1/integrations/authlib/minecraft", "/api/skin/{uuid}", "/api/cape/{uuid}",
                Map.of(), Map.of(), "vestalis", "/api/v1/profiles", "/api/v1/profiles/info",
                "/api/v1/file/{sourceId}"));
    }

    private GmlApiClient api(GmlEndpoints endpoints) {
        Http http = new Http(new Http.Settings(5000, 5000, "system", "", "system", null, ""));
        return new GmlApiClient(endpoints, http, new RequestLog(),
                new GmlApiClient.TokenSource() {
                    @Override
                    public String accessToken() {
                        return "token-1";
                    }

                    @Override
                    public String gameSessionToken() {
                        return "game-token";
                    }

                    @Override
                    public String hwid() {
                        return "hwid-1";
                    }

                    @Override
                    public String login() {
                        return "demo";
                    }

                    @Override
                    public String userUuid() {
                        return "uuid-1";
                    }
                },
                () -> CompletableFuture.completedFuture(false),
                8, 1, 50, 10, 5000, 5000, false,
                ru.gml.gmlgetout.packet.PacketRules::defaults);
    }

    private static byte[] serversDat(String ip) throws Exception {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        out.write(0x0a);
        writeUtf(out, "");
        out.write(0x09);
        writeUtf(out, "servers");
        out.write(0x0a);
        writeInt(out, 1);
        out.write(0x08);
        writeUtf(out, "name");
        writeUtf(out, "Vestalis");
        out.write(0x08);
        writeUtf(out, "ip");
        writeUtf(out, ip);
        out.write(0x01);
        writeUtf(out, "hidden");
        out.write(0);
        out.write(0);
        out.write(0);
        return out.toByteArray();
    }

    private static void writeUtf(java.io.ByteArrayOutputStream out, String value) throws Exception {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        out.write((bytes.length >>> 8) & 0xff);
        out.write(bytes.length & 0xff);
        out.write(bytes);
    }

    private static void writeInt(java.io.ByteArrayOutputStream out, int value) {
        out.write((value >>> 24) & 0xff);
        out.write((value >>> 16) & 0xff);
        out.write((value >>> 8) & 0xff);
        out.write(value & 0xff);
    }

    private static MockResponse json(String body) {
        return new MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setBody(body);
    }

    private static String envelope(Object payload, String payloadType) {
        JsonObject data = new JsonObject();
        data.addProperty("envelopeVersion", 1);
        data.addProperty("payloadType", payloadType);
        data.addProperty("signedAt", "2026-01-01T00:00:00Z");
        data.add("payload", Json.COMPACT.toJsonTree(payload));
        JsonObject signature = new JsonObject();
        signature.addProperty("keyId", "test");
        signature.addProperty("algorithm", "ed25519");
        signature.addProperty("value", "test");
        data.add("signature", signature);
        JsonObject envelope = new JsonObject();
        envelope.add("data", data);
        envelope.addProperty("status", "OK");
        envelope.addProperty("statusCode", 200);
        envelope.addProperty("message", "");
        envelope.add("errors", new com.google.gson.JsonArray());
        return Json.COMPACT.toJson(envelope);
    }
}
