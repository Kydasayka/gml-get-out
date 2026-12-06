package ru.gml.gmlbridge.authlib;

import java.util.UUID;

/** Token/profile view used by the local authlib server. Implemented by SessionManager. */
public interface BridgeTokens {
    String gameSessionToken();

    String accessToken();

    String hwid();

    boolean signedIn();

    boolean refresh();

    /** Creates a GML game session if one is not active. Called lazily before a Minecraft join. */
    boolean ensureGameSession();

    PlayerInfo player();

    String profileSlug();

    /** Launch session id from the GML game session; sent to authlib upstream as X-GML-Launch-Session-Id. */
    default String launchSessionId() {
        return null;
    }

    /** Runtime posture digest from the GML game session; sent as X-GML-Runtime-Posture-Digest. */
    default String runtimePostureDigest() {
        return null;
    }

    record PlayerInfo(UUID uuid, String name) {
        public String uuidNoDashes() {
            return uuid == null ? "" : uuid.toString().replace("-", "");
        }
    }
}
