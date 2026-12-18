package ru.gml.gmlgetout.mixin;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

class EarlyAuthlibForwarderTest {
    @Test
    void forwarderBindsARealPortAndRelaysToTheFunctionalBridge() throws Exception {
        MockWebServer upstream = new MockWebServer();
        upstream.start();
        try {
            upstream.enqueue(new MockResponse().setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("{\"id\":\"abc\"}"));
            EarlyConfig config = new EarlyConfig(true, "127.0.0.1", 0, "proxy",
                    "http://example.invalid/authlib", Path.of("config/gmlgetout/authlib"),
                    "https://example.invalid", "", false);
            try (EarlyAuthlibForwarder forwarder = EarlyAuthlibForwarder.create(config)) {
                assertFalse(forwarder.baseUrl().endsWith(":0"));
                System.setProperty(EarlyAuthlibForwarder.TARGET_PROPERTY, upstream.url("").toString());
                HttpResponse<String> response = HttpClient.newHttpClient().send(
                        HttpRequest.newBuilder(URI.create(forwarder.baseUrl() + "/sessionserver/session/minecraft/hasJoined?username=Demo&serverId=x"))
                                .timeout(Duration.ofSeconds(5)).GET().build(),
                        HttpResponse.BodyHandlers.ofString());
                assertEquals(200, response.statusCode());
                assertTrue(response.body().contains("\"id\":\"abc\""));
                var recorded = upstream.takeRequest();
                assertTrue(recorded.getPath().startsWith("/sessionserver/session/minecraft/hasJoined"));
                assertTrue(recorded.getPath().contains("username=Demo"));
            }
            System.clearProperty(EarlyAuthlibForwarder.TARGET_PROPERTY);
        } finally {
            upstream.shutdown();
            System.clearProperty(EarlyAuthlibForwarder.TARGET_PROPERTY);
            System.clearProperty(EarlyAuthlibForwarder.FORWARDER_PROPERTY);
        }
    }

    @Test
    void publicKeysAreServedWithoutAContext() throws Exception {
        Path keyDir = java.nio.file.Files.createTempDirectory("gmlgetout-keys");
        ru.gml.gmlgetout.authlib.TextureSigner signer = new ru.gml.gmlgetout.authlib.TextureSigner(keyDir);
        MockWebServer upstream = new MockWebServer();
        upstream.start();
        try {
            String metadata = new com.google.gson.Gson().toJson(java.util.Map.of(
                    "signaturePublickey", signer.publicPem(),
                    "skinDomains", java.util.List.of("launcher.example", ".launcher.example")));
            upstream.enqueue(new MockResponse().setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody(metadata));
            EarlyConfig config = new EarlyConfig(true, "127.0.0.1", 0, "proxy",
                    upstream.url("/authlib").toString(), keyDir,
                    "https://launcher.example", "", false);
            try (EarlyAuthlibForwarder forwarder = EarlyAuthlibForwarder.create(config)) {
                HttpResponse<String> response = HttpClient.newHttpClient().send(
                        HttpRequest.newBuilder(URI.create(forwarder.baseUrl() + "/services/publickeys"))
                                .timeout(Duration.ofSeconds(10)).GET().build(),
                        HttpResponse.BodyHandlers.ofString());
                assertEquals(200, response.statusCode());
                assertTrue(response.body().contains("profilePropertyKeys"));
                assertTrue(response.body().contains("\"publicKey\""));
                assertTrue(response.body().contains(signer.publicBase64()));
                assertTrue(SkinDomainPolicy.check("https://launcher.example/skin.png"));
            }
        } finally {
            upstream.shutdown();
            System.clearProperty(EarlyAuthlibForwarder.FORWARDER_PROPERTY);
        }
    }

    @Test
    void publicKeysAcceptTheVestalisSignaturePublicKeyCasing() throws Exception {
        Path keyDir = java.nio.file.Files.createTempDirectory("gmlgetout-keys-vestalis");
        ru.gml.gmlgetout.authlib.TextureSigner signer = new ru.gml.gmlgetout.authlib.TextureSigner(keyDir);
        MockWebServer upstream = new MockWebServer();
        upstream.start();
        try {
            String metadata = new com.google.gson.Gson().toJson(java.util.Map.of(
                    "signaturePublicKey", signer.publicPem(),
                    "skinDomains", java.util.List.of("vestalis.xyz", ".vestalis.xyz")));
            upstream.enqueue(new MockResponse().setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody(metadata));
            EarlyConfig config = new EarlyConfig(true, "127.0.0.1", 0, "proxy",
                    upstream.url("/authlib").toString(), keyDir,
                    "https://gmlfr.vestalis.xyz", "", false);
            try (EarlyAuthlibForwarder forwarder = EarlyAuthlibForwarder.create(config)) {
                HttpResponse<String> response = HttpClient.newHttpClient().send(
                        HttpRequest.newBuilder(URI.create(forwarder.baseUrl() + "/services/publickeys"))
                                .timeout(Duration.ofSeconds(10)).GET().build(),
                        HttpResponse.BodyHandlers.ofString());
                assertEquals(200, response.statusCode());
                assertTrue(response.body().contains("profilePropertyKeys"));
                assertTrue(response.body().contains(signer.publicBase64()));
                assertTrue(SkinDomainPolicy.check("https://vestalis.xyz/skin.png"));
            }
        } finally {
            upstream.shutdown();
            System.clearProperty(EarlyAuthlibForwarder.FORWARDER_PROPERTY);
        }
    }
}
