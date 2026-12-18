package ru.gml.gmlgetout.api;

import com.google.gson.JsonElement;
import com.google.gson.annotations.SerializedName;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Gson models for the GML v1/v2 contract. Unknown fields are ignored intentionally. */
public final class GmlModels {
    private GmlModels() {
    }

    // ------------------------------------------------------------------ envelopes and errors

    public static class Envelope<T> {
        public T data;
        public String status;
        public int statusCode;
        public String message;
        public List<ApiError> errors;
    }

    public static class SignedData<T> {
        public int envelopeVersion;
        public String payloadType;
        public String signedAt;
        public T payload;
        public Signature signature;
    }

    public static class Signature {
        public String keyId;
        public String algorithm;
        public String value;
    }

    public static class ApiError {
        public String errorCode;
        public String message;
        public Integer retryAfterSeconds;
        public String traceId;
        public JsonElement details;
    }

    // ------------------------------------------------------------------ login / session

    public static class LoginRequest {
        @SerializedName("Login")
        public String login;
        @SerializedName("Password")
        public String password;
        @SerializedName("Totp")
        public String totp;
        @SerializedName("TwoFactorCode")
        public String twoFactorCode;
        @SerializedName("AccessToken")
        public String accessToken;
        @SerializedName("ProofPublicKey")
        public String proofPublicKey;
        @SerializedName("ProofKeyAlgorithm")
        public String proofKeyAlgorithm;
        @SerializedName("MachineClientKind")
        public String machineClientKind;
        @SerializedName("ProtocolVersion")
        public int protocolVersion;
        @SerializedName("RememberDeviceRequested")
        public boolean rememberDeviceRequested;
        @SerializedName("SecureStorageAvailable")
        public boolean secureStorageAvailable;
        @SerializedName("DeviceLabel")
        public String deviceLabel;
        @SerializedName("Platform")
        public String platform;
        @SerializedName("LauncherVersion")
        public String launcherVersion;
    }

    public static class Player {
        public String gmlPlayerId;
        public String websiteUserId;
        public String userUuid;
        public String login;
    }

    public static class LoginResponse {
        public String accessToken;
        public String tokenType;
        public String expiresAt;
        public Player player;
        public String errorCode;
        public String message;
        public Integer retryAfterSeconds;
        public String serverTime;
        public String sessionId;
        public String refreshCredential;
        public String refreshExpiresAt;
        public JsonElement trustedDevice;
        public boolean rememberDeviceAccepted;
        public List<String> gmlCapabilities;
    }

    public static class SessionResponse {
        public String accessToken;
        public String tokenType;
        public String gmlPlayerId;
        public String websiteUserId;
        public String userUuid;
        public String login;
        public String expiresAt;
        public String sessionId;
        public String serverTime;
        public JsonElement trustedDevice;
        public List<String> gmlCapabilities;
        public String errorCode;
        public String message;
        public Integer retryAfterSeconds;
    }

    public static class RefreshChallengeRequest {
        @SerializedName("RefreshCredential")
        public String refreshCredential;
        @SerializedName("TrustedDeviceId")
        public String trustedDeviceId;
        @SerializedName("MachineClientKind")
        public String machineClientKind;
        @SerializedName("ProtocolVersion")
        public int protocolVersion;
        @SerializedName("VerifyBodySha256Hex")
        public String verifyBodySha256Hex;
    }

    public static class RefreshChallengeResponse {
        public String challengeId;
        public String purpose;
        public String method;
        public String path;
        public String bodySha256Hex;
        public String sessionId;
        public String expiresAt;
        public String errorCode;
        public String message;
        public Integer retryAfterSeconds;
    }

    public static class RefreshVerifyRequest {
        @SerializedName("RefreshCredential")
        public String refreshCredential;
        @SerializedName("TrustedDeviceId")
        public String trustedDeviceId;
    }

    public static class RefreshVerifyResponse {
        public String accessToken;
        public String tokenType;
        public String expiresAt;
        public String sessionId;
        public String refreshCredential;
        public String refreshExpiresAt;
        public Player player;
        public String errorCode;
        public String message;
        public Integer retryAfterSeconds;
        public List<String> gmlCapabilities;
    }

    public static class ProofChallengeRequest {
        @SerializedName("Purpose")
        public String purpose;
        @SerializedName("Method")
        public String method;
        @SerializedName("Path")
        public String path;
        @SerializedName("BodySha256Hex")
        public String bodySha256Hex;
        @SerializedName("MachineClientKind")
        public String machineClientKind;
        @SerializedName("ProtocolVersion")
        public int protocolVersion;
    }

    public static class ProofChallengeResponse {
        public String challengeId;
        public String purpose;
        public String method;
        public String path;
        public String bodySha256Hex;
        public String sessionId;
        public String expiresAt;
        public String errorCode;
        public String message;
        public Integer retryAfterSeconds;
    }

    public static class GameSessionRequest {
        @SerializedName("ProfileName")
        public String profileName;
        @SerializedName("ManifestId")
        public String manifestId;
        @SerializedName("ClientSessionId")
        public String clientSessionId;
        @SerializedName("LifecyclePhase")
        public String lifecyclePhase;
        @SerializedName("Posture")
        public Posture posture;
    }

    public static class Posture {
        @SerializedName("ManifestId")
        public String manifestId;
        @SerializedName("LauncherRevision")
        public String launcherRevision;
        @SerializedName("LauncherChannel")
        public String launcherChannel;
        @SerializedName("LauncherRid")
        public String launcherRid;
        @SerializedName("SelfCheckStatus")
        public String selfCheckStatus;
        @SerializedName("JvmArgsDigest")
        public String jvmArgsDigest;
        @SerializedName("ClasspathDigest")
        public String classpathDigest;
        @SerializedName("AuthlibDigest")
        public String authlibDigest;
        @SerializedName("LockedContentDigest")
        public String lockedContentDigest;
        @SerializedName("FingerprintClusterId")
        public String fingerprintClusterId;
        @SerializedName("AttachHardeningRequired")
        public boolean attachHardeningRequired;
        @SerializedName("AttachHardeningPresent")
        public boolean attachHardeningPresent;
        @SerializedName("UndeclaredJavaAgents")
        public List<String> undeclaredJavaAgents;
        @SerializedName("RuntimePostureDigest")
        public String runtimePostureDigest;
    }

    public static class GameSessionResponse {
        public String gameSessionToken;
        public String tokenType;
        public String sessionId;
        public String expiresAt;
        public String errorCode;
        public String message;
        public Integer retryAfterSeconds;
        public String launchSessionId;
        public Integer firstHeartbeatMinSeconds;
        public Integer firstHeartbeatMaxSeconds;
        public Integer heartbeatMinSeconds;
        public Integer heartbeatMaxSeconds;
        public Integer heartbeatStaleSeconds;
    }

    public static class HeartbeatRequest {
        @SerializedName("LaunchSessionId")
        public String launchSessionId;
        @SerializedName("Sequence")
        public long sequence;
        @SerializedName("ObservedAt")
        public String observedAt;
        @SerializedName("LauncherRevision")
        public String launcherRevision;
        @SerializedName("LauncherChannel")
        public String launcherChannel;
        @SerializedName("LauncherRid")
        public String launcherRid;
        @SerializedName("SelfCheckStatus")
        public String selfCheckStatus;
        @SerializedName("LifecyclePhase")
        public String lifecyclePhase;
        @SerializedName("MonitorStatus")
        public String monitorStatus;
        @SerializedName("JvmAlive")
        public boolean jvmAlive;
        @SerializedName("RuntimePostureDigest")
        public String runtimePostureDigest;
        @SerializedName("DetailsCode")
        public String detailsCode;
    }

    public static class LogoutRequest {
        @SerializedName("RefreshCredential")
        public String refreshCredential;
        @SerializedName("SessionId")
        public String sessionId;
        @SerializedName("Reason")
        public String reason;
    }

    // ------------------------------------------------------------------ catalog

    public static class CatalogPayload {
        public int schemaVersion;
        public String subjectId;
        public String username;
        public String catalogRevision;
        public String generatedAt;
        public String expiresAt;
        public List<ProfileEntry> profiles = new ArrayList<>();
    }

    public static class ProfileEntry {
        public String profileSlug;
        public String displayName;
        public String description;
        public boolean enabled;
        public String minecraftVersion;
        public String loader;
        public String loaderVersion;
        public int recommendedRam;
        public String iconArtifactId;
        public String backgroundArtifactId;
        public String currentManifestId;
        public String revision;
        public String generatedAt;
        public String expiresAt;
        public int minLauncherRevision;
        public String minLauncherVersion;
        public int mediaPolicyVersion;
        public String mediaRevision;
        public List<JsonElement> mediaOrigins = new ArrayList<>();
        public Artwork artwork;
    }

    public static class Artwork {
        public MediaArtifact icon;
        public MediaArtifact background;
    }

    public static class MediaArtifact {
        public String url;
        public String hashAlgorithm;
        public String hash;
        public long size;
        public String contentType;
    }

    // ------------------------------------------------------------------ Vestalis profile catalog

    /** GET /api/v1/profiles list item (Vestalis Launcher 2026.12.4). */
    public static class VestalisProfile {
        public String name;
        public String displayName;
        public String createDate;
        public String description;
        public String gameVersion;
        public String launchVersion;
        public String iconBase64;
        public String background;
        public boolean isEnabled;
        public int priority;
        public int recommendedRam;
        public String jvmArguments;
        public String gameArguments;
        public int state;
        public int loader;
        public List<VestalisServer> servers = new ArrayList<>();
        public String azLinkName;
    }

    public static class VestalisServer {
        public String name;
        public String version;
        public boolean isOnline;
        public int online;
        public int maxOnline;
        public Double tps;
    }

    /**
     * POST /api/v1/profiles/info body. Field names and order mirror the Vestalis Launcher capture; the endpoint
     * authenticates with the raw access token in the Authorization header (no Bearer prefix).
     */
    public static class VestalisProfileInfoRequest {
        @SerializedName("isFullScreen")
        public boolean isFullScreen;
        @SerializedName("osArchitecture")
        public String osArchitecture;
        @SerializedName("osType")
        public String osType;
        @SerializedName("profileName")
        public String profileName;
        @SerializedName("ramSize")
        public int ramSize;
        @SerializedName("userAccessToken")
        public String userAccessToken;
        @SerializedName("userName")
        public String userName;
        @SerializedName("userUuid")
        public String userUuid;
        @SerializedName("windowHeight")
        public int windowHeight;
        @SerializedName("windowWidth")
        public int windowWidth;
    }

    /** Profile detail returned by POST /api/v1/profiles/info. */
    public static class VestalisProfileInfo {
        public String javaPath;
        public String profileName;
        public int loader;
        public String displayName;
        public String minecraftVersion;
        public String clientVersion;
        public String launchVersion;
        public String iconBase64;
        public String description;
        @SerializedName("releativePath")
        public String releativePath;
        public String arguments;
        public boolean isEnabled;
        public int priority;
        public int recommendedRam;
        public String jvmArguments;
        public String gameArguments;
        public boolean hasUpdate;
        public int state;
        public List<VestalisFile> files = new ArrayList<>();
        public List<JsonElement> whiteListFolders = new ArrayList<>();
        public List<JsonElement> whiteListFiles = new ArrayList<>();
        public List<JsonElement> usersWhiteList = new ArrayList<>();
        public String background;
    }

    public static class VestalisFile {
        public String name;
        public String directory;
        public long size;
        public String hash;
    }

    // ------------------------------------------------------------------ manifest

    public static class ManifestPayload {
        public int schemaVersion;
        public String manifestId;
        public String revision;
        public String profileSlug;
        public String profileName;
        public String generatedAt;
        public String expiresAt;
        public List<JsonElement> scopes = new ArrayList<>();
        public List<ManifestFile> files = new ArrayList<>();
        public List<OptionalComponent> optionalComponents = new ArrayList<>();
        public List<JsonElement> optionalCategories = new ArrayList<>();
        public List<JsonElement> optionalConflictGroups = new ArrayList<>();
        public CleanupProtection cleanupProtection;
        public int minLauncherRevision;
        public String minLauncherVersion;
        public int mediaPolicyVersion;
        public String mediaRevision;
        public List<JsonElement> mediaOrigins = new ArrayList<>();
        public ProfileSettings profileSettings;
        public RuntimePosturePolicy runtimePosturePolicy;
        public LaunchTemplate launchTemplate;
        public List<JsonElement> deliveryArchives = new ArrayList<>();
        public JsonElement deliveryPlanningIndex;
        public JsonElement runtimeProtectionPolicy;
        public JsonElement javaSideVerifierPolicy;
        public String runtimePreparationInputsDigest;
        public int deliveryContractVersion;
        public List<PlatformVariant> platformVariants = new ArrayList<>();
        public ModCatalog modCatalog;
        public List<DirectoryMode> directoryModes = new ArrayList<>();
    }

    public static class ManifestFile {
        public String path;
        public long size;
        public String hashAlgorithm;
        public String hash;
        public String eTag;
        public String sourceId;
        public String policy;
        public String scopeId;
        public String optionalId;
        public Long resetRevision;

        public boolean optional() {
            return optionalId != null && !optionalId.isBlank();
        }

        public boolean required() {
            return "required".equalsIgnoreCase(policy);
        }
    }

    public static class OptionalComponent {
        public String optionalId;
        public String displayName;
        public String description;
        public List<String> filePaths = new ArrayList<>();
        public String categoryId;
        public int order;
        public boolean defaultEnabled;
        public String componentType;
        public String componentRole;
        public List<String> requires = new ArrayList<>();
        public List<String> conflictsWith = new ArrayList<>();
        public List<String> conflictGroups = new ArrayList<>();
        public List<JsonElement> availabilityRules = new ArrayList<>();
    }

    public static class CleanupProtection {
        public List<String> exactFiles = new ArrayList<>();
        public List<String> recursiveDirectories = new ArrayList<>();
    }

    public static class ProfileSettings {
        public String description;
        public String iconArtifactId;
        public String backgroundArtifactId;
        public String minecraftVersion;
        public String loader;
        public String loaderVersion;
        public int recommendedRam;
        public String launchPresetId;
        public boolean enabled;
        public JavaRuntimePolicy javaRuntimePolicy;
        public String assetIndex;
    }

    public static class JavaRuntimePolicy {
        public String recommendedRuntimeKey;
        public List<String> allowedRuntimeKeys = new ArrayList<>();
    }

    public static class RuntimePosturePolicy {
        public String jvmArgsDigest;
        public String classpathDigest;
        public List<String> classpathEntryPaths = new ArrayList<>();
        public List<String> authlibDigests = new ArrayList<>();
        public List<String> allowedLauncherChannels = new ArrayList<>();
        public List<String> allowedLauncherRids = new ArrayList<>();
    }

    public static class LaunchTemplate {
        public int schemaVersion;
        public String profileSlug;
        public String workingDirectory;
        public String javaRuntimeRef;
        public String mainClass;
        public List<String> classpathEntries = new ArrayList<>();
        public String nativeLibraryPath;
        public Constraints constraints;
        public Server server;
        public List<String> allowedPlaceholders = new ArrayList<>();
        public ArgumentGroups argumentGroups;
        public String assetIndex;
    }

    public static class Constraints {
        public Ram ram;
        public Window window;
    }

    public static class Ram {
        public int minMb;
        public int maxMb;
        public int recommendedMb;
    }

    public static class Window {
        public int minWidth;
        public int minHeight;
        public int maxWidth;
        public int maxHeight;
        public boolean allowFullscreen;
    }

    public static class Server {
        public String host;
        public int port;
    }

    public static class ArgumentGroups {
        public List<String> alwaysJvm = new ArrayList<>();
        public List<String> onlineOnlyJvm = new ArrayList<>();
        public List<String> offlineOnlyJvm = new ArrayList<>();
        public List<String> alwaysGame = new ArrayList<>();
        public List<String> onlineOnlyGame = new ArrayList<>();
        public List<String> offlineOnlyGame = new ArrayList<>();
    }

    public static class PlatformVariant {
        public String platform;
        public List<String> selectedFilePaths = new ArrayList<>();
        public List<JsonElement> scopes = new ArrayList<>();
        public RuntimePosturePolicy runtimePosturePolicy;
        public LaunchTemplate launchTemplate;
        public List<JsonElement> deliveryArchives = new ArrayList<>();
        public String runtimePreparationInputsDigest;
    }

    public static class ModCatalog {
        public List<ModCatalogEntry> entries = new ArrayList<>();
    }

    public static class ModCatalogEntry {
        public String canonicalId;
        public String name;
        public String description;
        public String projectUrl;
        public String classification;
        public String optionalComponentId;
        public ModIcon icon;
    }

    public static class ModIcon {
        public String sourceId;
        public String hash;
        public long size;
    }

    public static class DirectoryMode {
        public String path;
        public String mode;
    }

    // ------------------------------------------------------------------ Java runtimes

    public static class JavaRuntimeManifestPayload {
        public int schemaVersion;
        public String profileSlug;
        public String profileRevision;
        public String manifestId;
        public String platform;
        public String javaPolicyRevision;
        public String recommendedRuntimeKey;
        public List<JavaRuntimeOption> options = new ArrayList<>();
    }

    public static class JavaRuntimeOption {
        public String runtimeKey;
        public String variantId;
        public int javaMajor;
        public String version;
        @com.google.gson.annotations.SerializedName("package")
        public JavaRuntimePackage packageInfo;
    }

    public static class JavaRuntimePackage {
        public String format;
        public String hashAlgorithm;
        public String hash;
        public String eTag;
        public long size;
        public String executableRelativePath;
        public String sourceKind;
        public String sourceLockId;
        public List<DownloadSource> downloadSources = new ArrayList<>();
    }

    public static class DownloadSource {
        public String kind;
        public String url;
    }

    // ------------------------------------------------------------------ authlib / skins

    public static class AuthlibMetadata {
        public Map<String, Object> meta;
        public List<String> skinDomains;
        public String signaturePublickey;
    }

    public static class TextureProperty {
        public String name = "textures";
        public String value;
        public String signature;
    }

    public static class SkinMedia {
        public String skinUrl;
        public String capeUrl;
        public String skinModel;
        public String texturesValue;
        public byte[] image;
        public String contentType;
    }
}
