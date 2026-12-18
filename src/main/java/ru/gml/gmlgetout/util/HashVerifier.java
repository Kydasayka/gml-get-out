package ru.gml.gmlgetout.util;

import io.github.rctcwyvrn.blake3.Blake3;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Hash abstraction used for manifests and downloads. BLAKE3 is the default and preferred algorithm.
 * The disabled implementation never verifies anything and must only be used when the operator explicitly
 * turns hash verification off.
 */
public interface HashVerifier {
    String algorithm();

    byte[] digest(byte[] data);

    byte[] digest(InputStream input, long maxBytes) throws IOException;

    default Hasher newHasher() {
        return new Hasher() {
            private final java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();

            @Override
            public void update(byte[] data, int offset, int length) {
                buffer.write(data, offset, length);
            }

            @Override
            public byte[] digest() {
                return HashVerifier.this.digest(buffer.toByteArray());
            }
        };
    }

    interface Hasher {
        void update(byte[] data, int offset, int length);

        byte[] digest();

        default String hexDigest() {
            return HexFormat.of().formatHex(digest());
        }
    }

    default String hex(byte[] data) {
        return HexFormat.of().formatHex(digest(data));
    }

    default String hex(InputStream input, long maxBytes) throws IOException {
        return HexFormat.of().formatHex(digest(input, maxBytes));
    }

    default boolean verify(byte[] data, String expectedHex) {
        if (isDisabled()) {
            return true;
        }
        return normalize(expectedHex).equals(hex(data));
    }

    default boolean isDisabled() {
        return false;
    }

    static String normalize(String hash) {
        if (hash == null) {
            return "";
        }
        String value = hash.trim().toLowerCase(Locale.ROOT);
        if (value.startsWith("b3:")) {
            value = value.substring(3);
        }
        if (value.startsWith("blake3:")) {
            value = value.substring(7);
        }
        return value;
    }

    static HashVerifier forAlgorithm(String algorithm) {
        if (algorithm == null) {
            return blake3();
        }
        String normalized = algorithm.trim().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "blake3", "blake3-256", "b3" -> blake3();
            case "sha-256", "sha256" -> sha256();
            case "sha-1", "sha1" -> sha1();
            case "disabled", "none", "off" -> disabled();
            default -> blake3();
        };
    }

    static HashVerifier blake3() {
        return Blake3Verifier.INSTANCE;
    }

    static HashVerifier sha256() {
        return Sha256Verifier.INSTANCE;
    }

    static HashVerifier sha1() {
        return Sha1Verifier.INSTANCE;
    }

    static HashVerifier disabled() {
        return DisabledVerifier.INSTANCE;
    }

    final class Blake3Verifier implements HashVerifier {
        private static final Blake3Verifier INSTANCE = new Blake3Verifier();

        @Override
        public String algorithm() {
            return "blake3-256";
        }

        @Override
        public byte[] digest(byte[] data) {
            Blake3 hasher = Blake3.newInstance();
            hasher.update(data);
            return hasher.digest();
        }

        @Override
        public byte[] digest(InputStream input, long maxBytes) throws IOException {
            Hasher hasher = newHasher();
            byte[] buffer = new byte[64 * 1024];
            long total = 0;
            int read;
            while ((read = input.read(buffer)) >= 0) {
                if (read == 0) {
                    continue;
                }
                total += read;
                if (maxBytes > 0 && total > maxBytes) {
                    throw new IOException("Stream exceeds limit of " + maxBytes + " bytes");
                }
                hasher.update(buffer, 0, read);
            }
            return hasher.digest();
        }

        @Override
        public Hasher newHasher() {
            Blake3 hasher = Blake3.newInstance();
            return new Hasher() {
                @Override
                public void update(byte[] data, int offset, int length) {
                    if (length == data.length && offset == 0) {
                        hasher.update(data);
                    } else {
                        hasher.update(java.util.Arrays.copyOfRange(data, offset, offset + length));
                    }
                }

                @Override
                public byte[] digest() {
                    return hasher.digest();
                }
            };
        }
    }

    final class Sha256Verifier implements HashVerifier {
        private static final Sha256Verifier INSTANCE = new Sha256Verifier();

        @Override
        public String algorithm() {
            return "sha-256";
        }

        @Override
        public byte[] digest(byte[] data) {
            return messageDigest().digest(data);
        }

        @Override
        public byte[] digest(InputStream input, long maxBytes) throws IOException {
            Hasher hasher = newHasher();
            byte[] buffer = new byte[64 * 1024];
            long total = 0;
            int read;
            while ((read = input.read(buffer)) >= 0) {
                if (read == 0) {
                    continue;
                }
                total += read;
                if (maxBytes > 0 && total > maxBytes) {
                    throw new IOException("Stream exceeds limit of " + maxBytes + " bytes");
                }
                hasher.update(buffer, 0, read);
            }
            return hasher.digest();
        }

        @Override
        public Hasher newHasher() {
            MessageDigest digest = messageDigest();
            return new Hasher() {
                @Override
                public void update(byte[] data, int offset, int length) {
                    digest.update(data, offset, length);
                }

                @Override
                public byte[] digest() {
                    return digest.digest();
                }
            };
        }

        private static MessageDigest messageDigest() {
            try {
                return MessageDigest.getInstance("SHA-256");
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException("SHA-256 is unavailable", e);
            }
        }
    }

    final class Sha1Verifier implements HashVerifier {
        private static final Sha1Verifier INSTANCE = new Sha1Verifier();

        @Override
        public String algorithm() {
            return "sha-1";
        }

        @Override
        public byte[] digest(byte[] data) {
            return messageDigest().digest(data);
        }

        @Override
        public byte[] digest(InputStream input, long maxBytes) throws IOException {
            Hasher hasher = newHasher();
            byte[] buffer = new byte[64 * 1024];
            long total = 0;
            int read;
            while ((read = input.read(buffer)) >= 0) {
                if (read == 0) {
                    continue;
                }
                total += read;
                if (maxBytes > 0 && total > maxBytes) {
                    throw new IOException("Stream exceeds limit of " + maxBytes + " bytes");
                }
                hasher.update(buffer, 0, read);
            }
            return hasher.digest();
        }

        @Override
        public Hasher newHasher() {
            MessageDigest digest = messageDigest();
            return new Hasher() {
                @Override
                public void update(byte[] data, int offset, int length) {
                    digest.update(data, offset, length);
                }

                @Override
                public byte[] digest() {
                    return digest.digest();
                }
            };
        }

        private static MessageDigest messageDigest() {
            try {
                return MessageDigest.getInstance("SHA-1");
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException("SHA-1 is unavailable", e);
            }
        }
    }

    final class DisabledVerifier implements HashVerifier {
        private static final DisabledVerifier INSTANCE = new DisabledVerifier();

        @Override
        public String algorithm() {
            return "disabled";
        }

        @Override
        public byte[] digest(byte[] data) {
            return new byte[0];
        }

        @Override
        public byte[] digest(InputStream input, long maxBytes) {
            return new byte[0];
        }

        @Override
        public Hasher newHasher() {
            return new Hasher() {
                @Override
                public void update(byte[] data, int offset, int length) {
                }

                @Override
                public byte[] digest() {
                    return new byte[0];
                }
            };
        }

        @Override
        public String hex(byte[] data) {
            return "";
        }

        @Override
        public String hex(InputStream input, long maxBytes) {
            return "";
        }

        @Override
        public boolean verify(byte[] data, String expectedHex) {
            return true;
        }

        @Override
        public boolean isDisabled() {
            return true;
        }
    }

    static String sha256Hex(String value) {
        return HexFormat.of().formatHex(Sha256Verifier.messageDigest().digest(value.getBytes(StandardCharsets.UTF_8)));
    }
}
