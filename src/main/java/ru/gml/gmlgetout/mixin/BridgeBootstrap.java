package ru.gml.gmlgetout.mixin;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Starts the early authlib forwarder from the Mixin plugin, before Minecraft creates
 * YggdrasilAuthenticationService. EarlyConfig only reads a small properties file, so no NeoForge or Minecraft class
 * is loaded here. The forwarder has no mod state; it relays to the functional bridge through a system property.
 */
public final class BridgeBootstrap {
    private static final Logger LOG = LoggerFactory.getLogger("gmlgetout/bootstrap");
    private static volatile EarlyAuthlibForwarder forwarder;
    private static volatile EarlyConfig config;
    private static volatile boolean attempted;

    private BridgeBootstrap() {
    }

    public static synchronized void startEarly() {
        if (attempted) {
            return;
        }
        attempted = true;
        try {
            EarlyConfig earlyConfig = EarlyConfig.load();
            config = earlyConfig;
            if (!earlyConfig.enabled()) {
                LOG.info("GML authlib forwarder is disabled by early config; authlib will use the vanilla environment.");
                return;
            }
            forwarder = EarlyAuthlibForwarder.create(earlyConfig);
            BridgeState.setBaseUrl(forwarder.baseUrl());
            BridgeState.markEarlyStarted();
            SkinDomainPolicy.addDomains(java.util.List.of(
                    earlyConfig.baseUrl() == null ? "" : earlyConfig.baseUrl(),
                    earlyConfig.skinDomains() == null ? "" : earlyConfig.skinDomains()));
            String previousEnv = System.getProperty("minecraft.api.env");
            if (previousEnv != null && !previousEnv.equalsIgnoreCase("properties")) {
                LOG.warn("Replacing minecraft.api.env='{}' so authlib uses the GML bridge", previousEnv);
            }
            System.setProperty("minecraft.api.env", "properties");
            System.setProperty("minecraft.api.session.host", forwarder.baseUrl() + "/sessionserver");
            System.setProperty("minecraft.api.services.host", forwarder.baseUrl() + "/services");
            LOG.info("Early GML authlib forwarder started at {}", forwarder.baseUrl());
        } catch (Throwable e) {
            LOG.error("Unable to start the early GML authlib forwarder; authlib will not be redirected", e);
            if (forwarder != null) {
                try {
                    forwarder.close();
                } catch (RuntimeException ignored) {
                }
                forwarder = null;
            }
            BridgeState.setBaseUrl(null);
        }
    }

    public static EarlyAuthlibForwarder forwarder() {
        return forwarder;
    }

    public static EarlyConfig config() {
        return config;
    }

    public static boolean started() {
        return forwarder != null && BridgeState.available();
    }

    public static void close() {
        EarlyAuthlibForwarder current = forwarder;
        if (current != null) {
            current.close();
            forwarder = null;
        }
        BridgeState.setBaseUrl(null);
    }
}
