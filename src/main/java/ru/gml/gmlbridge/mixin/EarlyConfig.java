package ru.gml.gmlbridge.mixin;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Small subset of the client config read before NeoForge configs are available. No secrets here. */
public record EarlyConfig(
        boolean enabled,
        String host,
        int port,
        String mode,
        String upstreamUrl,
        Path keyDir,
        String baseUrl,
        String skinDomains,
        boolean allowNonLoopback
) {
    public static EarlyConfig load() {
        Path gameDir = Path.of(System.getProperty("user.dir", ".")).toAbsolutePath().normalize();
        Path file = gameDir.resolve("config").resolve("gmlbridge-bootstrap.properties");
        Properties properties = new Properties();
        if (Files.isRegularFile(file)) {
            try (InputStream input = Files.newInputStream(file)) {
                properties.load(input);
            } catch (IOException ignored) {
            }
        }
        boolean authlibEnabled = bool(properties, "authlibEnabled", true);
        boolean bridgeEnabled = bool(properties, "authlibBridgeEnabled", true);
        boolean mixin = bool(properties, "useMixinAuthlibRedirect", true);
        String mode = System.getProperty("gmlbridge.authlib.mode",
                properties.getProperty("authlibMode", "proxy"));
        String host = System.getProperty("gmlbridge.authlib.host",
                properties.getProperty("authlibBindHost", "127.0.0.1"));
        int port = integer(System.getProperty("gmlbridge.authlib.port", properties.getProperty("authlibPort", "0")), 0);
        boolean allowNonLoopback = bool(properties, "authlibAllowNonLoopback", false);
        if (!allowNonLoopback && !isLoopback(host)) {
            host = "127.0.0.1";
        }
        String upstream = System.getProperty("gmlbridge.authlib.upstream",
                properties.getProperty("authlibUpstreamUrl", "{baseUrl}/api/v1/integrations/authlib/minecraft"));
        Path keyDir = resolve(gameDir, properties.getProperty("authlibKeyDir", "config/gmlbridge/authlib"));
        String baseUrl = properties.getProperty("baseUrl", "https://launcher.inspirato-official.ru");
        String skinDomains = properties.getProperty("skinDomains", "");
        boolean enabled = authlibEnabled && bridgeEnabled && mixin && !mode.equalsIgnoreCase("disabled");
        return new EarlyConfig(enabled, host, Math.max(0, Math.min(65535, port)), mode, upstream, keyDir, baseUrl,
                skinDomains, allowNonLoopback);
    }

    public boolean proxyMode() {
        return !mode.equalsIgnoreCase("local") && !mode.equalsIgnoreCase("disabled");
    }

    private static Path resolve(Path gameDir, String value) {
        String expanded = value.replace("%USERPROFILE%", System.getProperty("user.home", "."));
        Path path = Path.of(expanded);
        return path.isAbsolute() ? path.normalize() : gameDir.resolve(path).normalize();
    }

    private static boolean bool(Properties properties, String key, boolean fallback) {
        String value = properties.getProperty(key);
        return value == null ? fallback : Boolean.parseBoolean(value);
    }

    private static int integer(String value, int fallback) {
        try {
            return value == null ? fallback : Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static boolean isLoopback(String host) {
        if (host == null) {
            return false;
        }
        String value = host.trim().toLowerCase(java.util.Locale.ROOT);
        return value.equals("127.0.0.1") || value.equals("localhost") || value.equals("::1") || value.equals("[::1]");
    }
}
