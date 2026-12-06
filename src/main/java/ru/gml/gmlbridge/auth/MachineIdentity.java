package ru.gml.gmlbridge.auth;

import ru.gml.gmlbridge.config.GmlBridgeConfig;
import ru.gml.gmlbridge.util.HashVerifier;
import ru.gml.gmlbridge.util.IO;
import ru.gml.gmlbridge.util.Platform;
import ru.gml.gmlbridge.util.SecureFiles;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Stable per-install identifiers and runtime introspection for the posture object. */
public final class MachineIdentity {
    private final Path randomHwidFile;
    private volatile String cachedHwid;

    public MachineIdentity(Path configDir) {
        this.randomHwidFile = configDir.resolve("hwid");
    }

    public String hwid() {
        String cached = cachedHwid;
        if (cached != null) {
            return cached;
        }
        String mode = GmlBridgeConfig.hwidMode();
        String value = switch (mode) {
            case "disabled" -> "";
            case "custom" -> {
                String custom = GmlBridgeConfig.CUSTOM_HWID.get();
                yield custom == null || custom.isBlank() ? realHwid() : custom.trim();
            }
            case "random" -> randomHwid();
            default -> realHwid();
        };
        cachedHwid = value;
        return value;
    }

    public void invalidate() {
        cachedHwid = null;
    }

    private String realHwid() {
        String host;
        try {
            host = InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            host = "unknown-host";
        }
        String material = String.join("|",
                System.getProperty("os.name", ""),
                System.getProperty("os.arch", ""),
                System.getProperty("os.version", ""),
                System.getProperty("user.name", ""),
                host,
                String.valueOf(Runtime.getRuntime().availableProcessors()),
                String.valueOf(Runtime.getRuntime().maxMemory()));
        return HashVerifier.blake3().hex(material.getBytes(StandardCharsets.UTF_8));
    }

    private String randomHwid() {
        try {
            if (Files.isRegularFile(randomHwidFile)) {
                String value = Files.readString(randomHwidFile, StandardCharsets.UTF_8).trim();
                if (!value.isBlank()) {
                    return value;
                }
            }
            String value = UUID.randomUUID().toString().replace("-", "");
            SecureFiles.createPrivateDirectory(randomHwidFile.toAbsolutePath().getParent());
            IO.atomicWriteString(randomHwidFile, value);
            SecureFiles.restrictToOwner(randomHwidFile);
            return value;
        } catch (IOException e) {
            // A random value that changes per launch is still safer than failing to launch. It is not logged.
            byte[] bytes = new byte[16];
            new SecureRandom().nextBytes(bytes);
            return java.util.HexFormat.of().formatHex(bytes);
        }
    }

    /** 64 lowercase hex characters. The cluster id is stable for this install but is not the raw HWID. */
    public String fingerprintClusterId() {
        String material = "gmlbridge-cluster-v1|" + hwid() + "|" + Platform.current().platformId() + "|"
                + System.getProperty("os.arch", "") + "|" + GmlBridgeConfig.baseUrl();
        return HashVerifier.blake3().hex(material.getBytes(StandardCharsets.UTF_8));
    }

    public List<String> javaAgents() {
        if (!GmlBridgeConfig.LIST_JAVA_AGENTS.get()) {
            return List.of();
        }
        List<String> agents = new ArrayList<>();
        for (String argument : ManagementFactory.getRuntimeMXBean().getInputArguments()) {
            if (argument == null || !argument.startsWith("-javaagent:")) {
                continue;
            }
            String value = argument.substring("-javaagent:".length());
            int equals = value.indexOf('=');
            if (equals >= 0) {
                value = value.substring(0, equals);
            }
            try {
                agents.add(Path.of(value).getFileName().toString());
            } catch (RuntimeException e) {
                agents.add("unknown-agent");
            }
        }
        return List.copyOf(agents);
    }

    public boolean javaAgentPresent() {
        return !javaAgents().isEmpty();
    }

    public boolean attachHardeningPresent(boolean mixinApplied) {
        String override = GmlBridgeConfig.ATTACH_HARDENING_PRESENT.get();
        if (override != null) {
            if (override.equalsIgnoreCase("true")) {
                return true;
            }
            if (override.equalsIgnoreCase("false")) {
                return false;
            }
        }
        boolean mixin = mixinApplied || Boolean.parseBoolean(System.getProperty("gmlbridge.authlib.mixinApplied", "false"));
        return mixin || javaAgentPresent();
    }

    public String selfCheckStatus() {
        String value = GmlBridgeConfig.SELF_CHECK_STATUS.get();
        return value == null || value.isBlank() ? "unknown" : value.toLowerCase(Locale.ROOT);
    }
}
