package ru.gml.gmlgetout.util;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class HashVerifierTest {
    @Test
    void blake3MatchesOfficialVectors() {
        assertEquals("af1349b9f5f9a1a6a0404dea36dcc9499bcb25c9adc112b7cc9a93cae41f3262",
                HashVerifier.blake3().hex(new byte[0]));
        assertEquals("6437b3ac38465133ffb63b75273a8db548c558465d79db03fd359c6cd5bd9d85",
                HashVerifier.blake3().hex("abc".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void streamingAndByteArrayResultsMatch() throws Exception {
        byte[] data = "a reasonably long test payload for streaming".getBytes(StandardCharsets.UTF_8);
        assertEquals(HashVerifier.blake3().hex(data),
                HashVerifier.blake3().hex(new ByteArrayInputStream(data), 0));
    }

    @Test
    void sha256MatchesKnownVector() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                HashVerifier.sha256().hex("abc".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void sha1MatchesKnownVectorAndAliases() {
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d",
                HashVerifier.sha1().hex("abc".getBytes(StandardCharsets.UTF_8)));
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d",
                HashVerifier.forAlgorithm("sha-1").hex("abc".getBytes(StandardCharsets.UTF_8)));
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d",
                HashVerifier.forAlgorithm("sha1").hex("abc".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void disabledVerifierNeverRejects() {
        assertTrue(HashVerifier.disabled().verify(new byte[]{1}, "definitely-wrong"));
        assertTrue(HashVerifier.disabled().isDisabled());
        assertEquals("", HashVerifier.disabled().hex(new byte[]{1}));
    }

    @Test
    void blobPrefixesAreNormalized() {
        assertEquals("abc", HashVerifier.normalize("b3:ABC"));
        assertEquals("abc", HashVerifier.normalize("blake3:abc"));
        assertEquals("abc", HashVerifier.normalize(" ABC "));
    }
}
