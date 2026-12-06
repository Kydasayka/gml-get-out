package ru.gml.gmlgetout.auth;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class ProofKeysTest {
    @Test
    void canonicalStringMatchesTheGmlContract() {
        String canonical = ProofKeys.canonical("challenge-1", "game-session", "POST",
                "/api/v1/launcher/auth/game-session", "abc123", "session-9");
        assertEquals("""
                gml-machine-client-proof-v1
                challenge-1
                game-session
                POST
                /api/v1/launcher/auth/game-session
                abc123
                session-9
                GML_LAUNCHER""", canonical);
    }

    @Test
    void generatedKeySignsAndVerifies() throws Exception {
        ProofKeys.ProofKey proof = ProofKeys.generate();
        assertFalse(proof.seedBase64Url().contains("="));
        assertFalse(proof.publicKeyBase64Url().contains("="));
        byte[] seed = proof.seed();
        assertEquals(32, seed.length);
        byte[] signature = ProofKeys.sign(seed, "canonical-value");
        assertTrue(ProofKeys.verify(proof.publicKey(), "canonical-value", signature));
        assertFalse(ProofKeys.verify(proof.publicKey(), "different-value", signature));
    }

    @Test
    void privateSeedRoundTripsThroughPkcs8() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("Ed25519");
        KeyPair pair = generator.generateKeyPair();
        byte[] encoded = pair.getPrivate().getEncoded();
        byte[] seed = Arrays.copyOfRange(encoded, encoded.length - 32, encoded.length);
        byte[] signature = ProofKeys.sign(seed, "round-trip");
        assertTrue(ProofKeys.verify(pair.getPublic(), "round-trip", signature));
        assertArrayEquals(seed, Arrays.copyOfRange(ProofKeys.privateKey(seed).getEncoded(),
                ProofKeys.privateKey(seed).getEncoded().length - 32, ProofKeys.privateKey(seed).getEncoded().length));
    }

    @Test
    void base64UrlEncodingUsesNoPadding() {
        byte[] bytes = new byte[]{1, 2, 3, 4, 5};
        String encoded = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        assertFalse(encoded.endsWith("="));
        assertEquals("AQIDBAU", encoded);
        assertTrue(ProofKeys.PROOF_PREFIX.getBytes(StandardCharsets.UTF_8).length > 0);
    }
}
