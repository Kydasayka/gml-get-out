package ru.gml.gmlgetout.pack;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;

/**
 * Minimal reader for Minecraft's uncompressed NBT {@code servers.dat}. It extracts the first visible server address so
 * the server screen can pre-fill the Vestalis profile server without shipping the whole launcher stack.
 */
public final class VestalisServerList {
    private VestalisServerList() {
    }

    public static String primaryAddress(byte[] data) {
        if (data == null || data.length == 0) {
            return null;
        }
        try {
            Reader reader = new Reader(data);
            return reader.readRoot();
        } catch (RuntimeException | IOException e) {
            return null;
        }
    }

    private static final class Reader {
        private final DataInputStream input;

        Reader(byte[] data) {
            this.input = new DataInputStream(new ByteArrayInputStream(data));
        }

        String readRoot() throws IOException {
            int rootType = input.readUnsignedByte();
            if (rootType != 10) {
                return null;
            }
            skipString();
            String fallback = null;
            String visible = null;
            while (true) {
                int type = input.readUnsignedByte();
                if (type == 0) {
                    break;
                }
                String name = readString();
                if (type == 9 && "servers".equals(name)) {
                    int elementType = input.readUnsignedByte();
                    int count = input.readInt();
                    if (count < 0 || count > 4096) {
                        return null;
                    }
                    for (int i = 0; i < count; i++) {
                        if (elementType != 10) {
                            skipPayload(elementType);
                            continue;
                        }
                        ServerEntry entry = readServer();
                        String address = cleanAddress(entry.ip());
                        if (address == null) {
                            continue;
                        }
                        if (fallback == null) {
                            fallback = address;
                        }
                        if (!entry.hidden() && visible == null) {
                            visible = address;
                        }
                    }
                } else {
                    skipPayload(type);
                }
            }
            return visible != null ? visible : fallback;
        }

        private ServerEntry readServer() throws IOException {
            String ip = null;
            boolean hidden = false;
            while (true) {
                int type = input.readUnsignedByte();
                if (type == 0) {
                    break;
                }
                String name = readString();
                if (type == 8 && "ip".equals(name)) {
                    ip = readString();
                } else if (type == 1 && "hidden".equals(name)) {
                    hidden = input.readByte() != 0;
                } else if (type == 3 && "hidden".equals(name)) {
                    hidden = input.readInt() != 0;
                } else {
                    skipPayload(type);
                }
            }
            return new ServerEntry(ip, hidden);
        }

        private static String cleanAddress(String value) {
            if (value == null) {
                return null;
            }
            String trimmed = value.trim();
            if (trimmed.isEmpty() || trimmed.length() > 512) {
                return null;
            }
            for (int i = 0; i < trimmed.length(); i++) {
                if (Character.isWhitespace(trimmed.charAt(i))) {
                    return null;
                }
            }
            return trimmed;
        }

        private void skipPayload(int type) throws IOException {
            switch (type) {
                case 1 -> input.skipNBytes(1);
                case 2 -> input.skipNBytes(2);
                case 3 -> input.skipNBytes(4);
                case 4 -> input.skipNBytes(8);
                case 5 -> input.skipNBytes(4);
                case 6 -> input.skipNBytes(8);
                case 7 -> {
                    int length = input.readInt();
                    skip(length);
                }
                case 8 -> skipString();
                case 9 -> {
                    int elementType = input.readUnsignedByte();
                    int count = input.readInt();
                    if (count < 0 || count > 1_000_000) {
                        throw new IOException("Invalid NBT list length");
                    }
                    for (int i = 0; i < count; i++) {
                        skipPayload(elementType);
                    }
                }
                case 10 -> {
                    while (true) {
                        int child = input.readUnsignedByte();
                        if (child == 0) {
                            break;
                        }
                        skipString();
                        skipPayload(child);
                    }
                }
                case 11 -> {
                    int length = input.readInt();
                    skip((long) length * 4L);
                }
                case 12 -> {
                    int length = input.readInt();
                    skip((long) length * 8L);
                }
                default -> throw new IOException("Unknown NBT tag " + type);
            }
        }

        private void skip(long bytes) throws IOException {
            if (bytes < 0) {
                throw new IOException("Negative NBT size");
            }
            input.skipNBytes(bytes);
        }

        private String readString() throws IOException {
            int length = input.readUnsignedShort();
            if (length < 0 || length > 32767) {
                throw new IOException("Invalid NBT string length");
            }
            byte[] bytes = input.readNBytes(length);
            if (bytes.length != length) {
                throw new IOException("Truncated NBT string");
            }
            return new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
        }

        private void skipString() throws IOException {
            int length = input.readUnsignedShort();
            skip(length);
        }
    }

    private record ServerEntry(String ip, boolean hidden) {
    }
}
