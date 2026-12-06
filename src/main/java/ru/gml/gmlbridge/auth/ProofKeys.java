package ru.gml.gmlbridge.auth;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;

/**
 * Ed25519 machine proof keys. The private seed is stored locally and never leaves the machine. The public key is
 * encoded as unpadded base64url exactly as required by the GML login contract.
 */
public final class ProofKeys {
    public static final String PROOF_PREFIX = "gml-machine-client-proof-v1";
    public static final String CLIENT_KIND = "GML_LAUNCHER";
    private static final byte[] PKCS8_PREFIX = new byte[]{
            0x30, 0x2e, 0x02, 0x01, 0x00, 0x30, 0x05, 0x06, 0x03, 0x2b, 0x65, 0x70, 0x04, 0x22, 0x04, 0x20
    };
    private static final byte[] X509_PREFIX = new byte[]{
            0x30, 0x2a, 0x30, 0x05, 0x06, 0x03, 0x2b, 0x65, 0x70, 0x03, 0x21, 0x00
    };
    private static final Base64.Encoder URL_ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder URL_DECODER = Base64.getUrlDecoder();
    private static final Base64.Encoder BASE64 = Base64.getEncoder();

    private ProofKeys() {
    }

    public record ProofKey(String seedBase64Url, String publicKeyBase64Url) {
        public byte[] seed() {
            return URL_DECODER.decode(seedBase64Url);
        }

        public PublicKey publicKey() {
            return publicKeyFromBase64Url(publicKeyBase64Url);
        }
    }

    public record ProofChallenge(
            String challengeId,
            String purpose,
            String method,
            String path,
            String bodySha256Hex,
            String sessionId
    ) {
        public String canonical() {
            return ProofKeys.canonical(challengeId, purpose, method, path, bodySha256Hex, sessionId);
        }
    }

    public static ProofKey generate() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("Ed25519");
            KeyPair pair = generator.generateKeyPair();
            byte[] encoded = pair.getPrivate().getEncoded();
            byte[] seed = Arrays.copyOfRange(encoded, encoded.length - 32, encoded.length);
            return new ProofKey(URL_ENCODER.encodeToString(seed), publicBase64Url(pair.getPublic()));
        } catch (Exception e) {
            throw new IllegalStateException("Unable to generate an Ed25519 proof key", e);
        }
    }

    public static ProofKey fromSeed(byte[] seed) {
        if (seed == null || seed.length != 32) {
            throw new IllegalArgumentException("Ed25519 seed must be exactly 32 bytes");
        }
        PrivateKey privateKey = privateKey(seed);
        // Java cannot derive the public key from an Ed25519 private key without signing. Callers that only have a
        // seed should persist the public half from login; this fallback is used only for verification helpers.
        return new ProofKey(URL_ENCODER.encodeToString(seed), "");
    }

    public static String canonical(String challengeId, String purpose, String method, String path,
                                    String bodySha256Hex, String sessionId) {
        return PROOF_PREFIX + "\n"
                + nullSafe(challengeId) + "\n"
                + nullSafe(purpose) + "\n"
                + nullSafe(method) + "\n"
                + nullSafe(path) + "\n"
                + nullSafe(bodySha256Hex) + "\n"
                + nullSafe(sessionId) + "\n"
                + CLIENT_KIND;
    }

    public static byte[] sign(String seedBase64Url, String canonical) {
        if (seedBase64Url == null || seedBase64Url.isBlank()) {
            throw new IllegalStateException("No Ed25519 proof seed is available; sign in again");
        }
        byte[] seed = URL_DECODER.decode(seedBase64Url);
        return sign(seed, canonical);
    }

    public static byte[] sign(byte[] seed, String canonical) {
        try {
            Signature signature = Signature.getInstance("Ed25519");
            signature.initSign(privateKey(seed), new SecureRandom());
            signature.update(canonical.getBytes(StandardCharsets.UTF_8));
            return signature.sign();
        } catch (Exception e) {
            throw new IllegalStateException("Unable to sign machine proof", e);
        }
    }

    public static String signBase64Url(String seedBase64Url, String canonical) {
        return URL_ENCODER.encodeToString(sign(seedBase64Url, canonical));
    }

    public static boolean verify(PublicKey publicKey, String canonical, byte[] signatureBytes) {
        try {
            Signature signature = Signature.getInstance("Ed25519");
            signature.initVerify(publicKey);
            signature.update(canonical.getBytes(StandardCharsets.UTF_8));
            return signature.verify(signatureBytes);
        } catch (Exception e) {
            return false;
        }
    }

    public static PrivateKey privateKey(byte[] seed) {
        if (seed == null || seed.length != 32) {
            throw new IllegalArgumentException("Ed25519 seed must be exactly 32 bytes");
        }
        try {
            byte[] encoded = new byte[PKCS8_PREFIX.length + seed.length];
            System.arraycopy(PKCS8_PREFIX, 0, encoded, 0, PKCS8_PREFIX.length);
            System.arraycopy(seed, 0, encoded, PKCS8_PREFIX.length, seed.length);
            return KeyFactory.getInstance("Ed25519").generatePrivate(new PKCS8EncodedKeySpec(encoded));
        } catch (Exception e) {
            throw new IllegalStateException("Unable to load Ed25519 private key", e);
        }
    }

    public static PublicKey publicKeyFromBase64Url(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Empty public key");
        }
        return publicKey(URL_DECODER.decode(value));
    }

    public static PublicKey publicKey(byte[] raw) {
        if (raw == null || raw.length != 32) {
            throw new IllegalArgumentException("Ed25519 public key must be exactly 32 bytes");
        }
        try {
            byte[] encoded = new byte[X509_PREFIX.length + raw.length];
            System.arraycopy(X509_PREFIX, 0, encoded, 0, X509_PREFIX.length);
            System.arraycopy(raw, 0, encoded, X509_PREFIX.length, raw.length);
            return KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(encoded));
        } catch (Exception e) {
            throw new IllegalStateException("Unable to load Ed25519 public key", e);
        }
    }

    public static String publicBase64Url(PublicKey publicKey) {
        byte[] encoded = publicKey.getEncoded();
        byte[] raw = Arrays.copyOfRange(encoded, encoded.length - 32, encoded.length);
        return URL_ENCODER.encodeToString(raw);
    }

    public static String publicBase64(PublicKey publicKey) {
        return BASE64.encodeToString(publicKey.getEncoded());
    }

    public static String seedBase64Url(byte[] seed) {
        return URL_ENCODER.encodeToString(seed);
    }

    public static ProofChallenge challenge(GmlModelsProofShim response) {
        return new ProofChallenge(response.challengeId(), response.purpose(), response.method(), response.path(),
                response.bodySha256Hex(), response.sessionId());
    }

    /** Keeps ProofKeys independent from Gson models while allowing the auth service to construct challenges. */
    public record GmlModelsProofShim(String challengeId, String purpose, String method, String path,
                                     String bodySha256Hex, String sessionId) {
    }

    private static String nullSafe(String value) {
        return value == null ? "" : value;
    }
}
