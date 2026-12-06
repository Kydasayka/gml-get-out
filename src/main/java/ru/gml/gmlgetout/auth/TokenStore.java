package ru.gml.gmlgetout.auth;

import com.google.gson.JsonObject;
import ru.gml.gmlgetout.util.IO;
import ru.gml.gmlgetout.util.Json;
import ru.gml.gmlgetout.util.SecureFiles;
import ru.gml.gmlgetout.util.TimeFormat;
import ru.gml.gmlgetout.util.Platform;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Stores access/refresh credentials and the Ed25519 seed. Supports memory, restricted file and Windows DPAPI-backed
 * storage. Tokens are never included in toString, logs or config export.
 */
public final class TokenStore {
    public enum Mode {
        MEMORY,
        FILE,
        KEYCHAIN
    }

    public static final class StoredSession {
        public int schemaVersion = 1;
        public String baseUrl;
        public String accessToken;
        public String tokenType = "Bearer";
        public String accessExpiresAt;
        public String refreshCredential;
        public String refreshExpiresAt;
        public String sessionId;
        public String gmlPlayerId;
        public String websiteUserId;
        public String userUuid;
        public String login;
        public String proofSeedBase64Url;
        public String proofPublicKeyBase64Url;
        public String trustedDeviceId;
        public String hwid;
        public String savedAt;
        public List<String> capabilities = new ArrayList<>();

        public StoredSession copy() {
            StoredSession copy = new StoredSession();
            copy.schemaVersion = schemaVersion;
            copy.baseUrl = baseUrl;
            copy.accessToken = accessToken;
            copy.tokenType = tokenType;
            copy.accessExpiresAt = accessExpiresAt;
            copy.refreshCredential = refreshCredential;
            copy.refreshExpiresAt = refreshExpiresAt;
            copy.sessionId = sessionId;
            copy.gmlPlayerId = gmlPlayerId;
            copy.websiteUserId = websiteUserId;
            copy.userUuid = userUuid;
            copy.login = login;
            copy.proofSeedBase64Url = proofSeedBase64Url;
            copy.proofPublicKeyBase64Url = proofPublicKeyBase64Url;
            copy.trustedDeviceId = trustedDeviceId;
            copy.hwid = hwid;
            copy.savedAt = savedAt;
            copy.capabilities = capabilities == null ? new ArrayList<>() : new ArrayList<>(capabilities);
            return copy;
        }

        public boolean hasAccessToken() {
            return accessToken != null && !accessToken.isBlank();
        }

        public boolean hasRefresh() {
            return refreshCredential != null && !refreshCredential.isBlank();
        }

        public boolean accessExpired() {
            return TimeFormat.isExpired(accessExpiresAt, java.time.Duration.ZERO);
        }

        @Override
        public String toString() {
            return "StoredSession{login='" + login + "', sessionId='" + sessionId + "', accessExpiresAt='"
                    + accessExpiresAt + "'}";
        }
    }

    private final Mode mode;
    private final Path file;
    private final Path dpapiFile;
    private volatile StoredSession memorySession;
    private volatile boolean dpapiAvailable = Platform.isWindows();

    public TokenStore(Mode mode, Path file) {
        this.mode = mode == null ? Mode.FILE : mode;
        this.file = file;
        this.dpapiFile = file == null ? null : file.resolveSibling(file.getFileName() + ".dpapi");
    }

    public StoredSession load() {
        if (mode == Mode.MEMORY) {
            return memorySession == null ? null : memorySession.copy();
        }
        try {
            if (mode == Mode.KEYCHAIN && dpapiAvailable) {
                StoredSession session = loadDpapi();
                if (session != null) {
                    memorySession = session;
                    return session.copy();
                }
            }
            if (file == null || !Files.isRegularFile(file)) {
                return null;
            }
            String json = Files.readString(file, StandardCharsets.UTF_8);
            StoredSession session = Json.fromJson(json, StoredSession.class);
            if (session == null) {
                return null;
            }
            memorySession = session;
            return session.copy();
        } catch (Exception e) {
            return null;
        }
    }

    public void save(StoredSession session) {
        if (session == null) {
            clear();
            return;
        }
        session.schemaVersion = 1;
        session.savedAt = TimeFormat.nowIso();
        memorySession = session.copy();
        if (mode == Mode.MEMORY) {
            return;
        }
        String json = Json.PRETTY.toJson(session);
        try {
            if (mode == Mode.KEYCHAIN && dpapiAvailable) {
                if (saveDpapi(json)) {
                    return;
                }
                // Falling back to a restricted file is explicit and logged by the caller through tokenStorage().
            }
            if (file == null) {
                return;
            }
            SecureFiles.createPrivateDirectory(file.toAbsolutePath().getParent());
            IO.atomicWriteString(file, json);
            SecureFiles.restrictToOwner(file);
        } catch (IOException e) {
            throw new IllegalStateException("Unable to save the token store", e);
        }
    }

    public void clear() {
        memorySession = null;
        try {
            if (file != null) {
                Files.deleteIfExists(file);
            }
            if (dpapiFile != null) {
                Files.deleteIfExists(dpapiFile);
            }
        } catch (IOException ignored) {
        }
    }

    public Mode mode() {
        return mode;
    }

    public Path file() {
        return file;
    }

    public boolean keychainFallback() {
        return mode == Mode.KEYCHAIN && !dpapiAvailable;
    }

    public JsonObject summary() {
        StoredSession session = memorySession;
        JsonObject summary = new JsonObject();
        if (session == null) {
            summary.addProperty("signedIn", false);
            return summary;
        }
        summary.addProperty("signedIn", session.hasAccessToken());
        summary.addProperty("login", session.login == null ? "" : session.login);
        summary.addProperty("sessionId", session.sessionId == null ? "" : session.sessionId);
        summary.addProperty("expiresAt", session.accessExpiresAt == null ? "" : session.accessExpiresAt);
        summary.addProperty("hasRefresh", session.hasRefresh());
        return summary;
    }

    private boolean saveDpapi(String json) {
        try {
            String encrypted = runPowerShell(
                    "$b=[Console]::In.ReadToEnd();"
                            + "$e=[Security.Cryptography.ProtectedData]::Protect("
                            + "[Text.Encoding]::UTF8.GetBytes($b),$null,'CurrentUser');"
                            + "[Convert]::ToBase64String($e)",
                    Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8)), 20_000);
            if (encrypted == null || encrypted.isBlank()) {
                return false;
            }
            if (dpapiFile == null) {
                return false;
            }
            SecureFiles.createPrivateDirectory(dpapiFile.toAbsolutePath().getParent());
            IO.atomicWriteString(dpapiFile, encrypted.trim());
            SecureFiles.restrictToOwner(dpapiFile);
            if (file != null) {
                Files.deleteIfExists(file);
            }
            return true;
        } catch (Exception e) {
            dpapiAvailable = false;
            return false;
        }
    }

    private StoredSession loadDpapi() {
        if (dpapiFile == null || !Files.isRegularFile(dpapiFile)) {
            return null;
        }
        try {
            String encrypted = Files.readString(dpapiFile, StandardCharsets.UTF_8).trim();
            String plainBase64 = runPowerShell(
                    "$b=[Console]::In.ReadToEnd();"
                            + "$e=[Convert]::FromBase64String($b);"
                            + "$p=[Security.Cryptography.ProtectedData]::Unprotect($e,$null,'CurrentUser');"
                            + "[Convert]::ToBase64String($p)",
                    encrypted, 20_000);
            if (plainBase64 == null || plainBase64.isBlank()) {
                return null;
            }
            String json = new String(Base64.getDecoder().decode(plainBase64.trim()), StandardCharsets.UTF_8);
            return Json.fromJson(json, StoredSession.class);
        } catch (Exception e) {
            return null;
        }
    }

    private static String runPowerShell(String command, String stdin, long timeoutMs) throws IOException {
        if (!Platform.isWindows()) {
            throw new IOException("DPAPI is only available on Windows");
        }
        Path temp = Files.createTempFile("gmlgetout-dpapi-", ".txt");
        try {
            Process process = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-Command", command)
                    .redirectErrorStream(true)
                    .redirectOutput(temp.toFile())
                    .start();
            try (java.io.OutputStream output = process.getOutputStream()) {
                output.write(stdin.getBytes(StandardCharsets.UTF_8));
            }
            boolean finished;
            try {
                finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                process.destroyForcibly();
                throw new IOException("Interrupted while waiting for DPAPI", e);
            }
            if (!finished) {
                process.destroyForcibly();
                throw new IOException("DPAPI command timed out");
            }
            if (process.exitValue() != 0) {
                throw new IOException("DPAPI command failed with exit code " + process.exitValue());
            }
            return Files.readString(temp, StandardCharsets.UTF_8).trim();
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    public static Mode parseMode(String value) {
        if (value == null) {
            return Mode.FILE;
        }
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "memory" -> Mode.MEMORY;
            case "keychain" -> Mode.KEYCHAIN;
            default -> Mode.FILE;
        };
    }
}
