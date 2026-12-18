package ru.gml.gmlgetout.config;

import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ru.gml.gmlgetout.GmlBridgeMod;
import ru.gml.gmlgetout.packet.PacketRules;
import ru.gml.gmlgetout.util.Platform;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

/**
 * Client configuration. Every value is editable in the GML settings screen; the TOML file remains the source of
 * truth. Values that affect the early authlib bootstrap are mirrored into gmlgetout-bootstrap.properties because the
 * Mixin plugin runs before NeoForge configs are loaded.
 */
public final class GmlBridgeConfig {
    private static final Logger LOG = LoggerFactory.getLogger("gmlgetout/config");

    /** Empty on purpose: the first launch asks the user to pick or install a preset. No server is pre-selected. */
    public static final String DEFAULT_BASE_URL = "";
    public static final String DEFAULT_UPSTREAM = "{baseUrl}/api/v1/integrations/authlib/minecraft";
    public static final String DEFAULT_TEXTS = "/api/v2/launcher/profile/media/skin/{uuid}";
    public static final String DEFAULT_CAPE = "/api/v2/launcher/profile/media/cape/{uuid}";
    public static final String DEFAULT_USER_AGENT = "GMLGetOut/1.1.0 (NeoForge 1.21.1)";

    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();
    private static final List<ConfigEntry> ENTRIES = new ArrayList<>();

    // Backend
    public static final ModConfigSpec.ConfigValue<String> BASE_URL;
    public static final ModConfigSpec.ConfigValue<String> API_V1_PREFIX;
    public static final ModConfigSpec.ConfigValue<String> API_V2_PREFIX;
    public static final ModConfigSpec.ConfigValue<String> CATALOG_MODE;
    public static final ModConfigSpec.ConfigValue<String> PROFILE_LIST_PATH;
    public static final ModConfigSpec.ConfigValue<String> PROFILE_INFO_PATH;
    public static final ModConfigSpec.ConfigValue<String> PROFILE_FILE_PATH;
    public static final ModConfigSpec.ConfigValue<String> PROFILE_INFO_OS_TYPE;
    public static final ModConfigSpec.ConfigValue<String> PROFILE_INFO_OS_ARCHITECTURE;
    public static final ModConfigSpec.IntValue PROFILE_INFO_RAM_MB;
    public static final ModConfigSpec.IntValue PROFILE_INFO_WINDOW_WIDTH;
    public static final ModConfigSpec.IntValue PROFILE_INFO_WINDOW_HEIGHT;
    public static final ModConfigSpec.BooleanValue PROFILE_INFO_FULLSCREEN;
    public static final ModConfigSpec.IntValue LAUNCHER_REVISION;
    public static final ModConfigSpec.ConfigValue<String> LAUNCHER_CHANNEL;
    public static final ModConfigSpec.ConfigValue<String> LAUNCHER_VERSION;
    public static final ModConfigSpec.ConfigValue<String> USER_AGENT;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> CUSTOM_HEADERS;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> CUSTOM_QUERY_PARAMS;
    public static final ModConfigSpec.IntValue CONNECT_TIMEOUT_MS;
    public static final ModConfigSpec.IntValue READ_TIMEOUT_MS;
    public static final ModConfigSpec.IntValue API_TIMEOUT_MS;
    public static final ModConfigSpec.IntValue DOWNLOAD_TIMEOUT_MS;
    public static final ModConfigSpec.IntValue RETRY_COUNT;
    public static final ModConfigSpec.IntValue RETRY_BACKOFF_MS;
    public static final ModConfigSpec.IntValue MAX_RETRY_AFTER_SECONDS;
    public static final ModConfigSpec.ConfigValue<String> PROXY_MODE;
    public static final ModConfigSpec.ConfigValue<String> PROXY_URL;
    public static final ModConfigSpec.ConfigValue<String> TLS_MODE;
    public static final ModConfigSpec.ConfigValue<String> TRUST_STORE_PATH;
    public static final ModConfigSpec.ConfigValue<String> TRUST_STORE_PASSWORD;
    public static final ModConfigSpec.BooleanValue REQUEST_LOG_ENABLED;
    public static final ModConfigSpec.BooleanValue REQUEST_LOG_REDACT;
    public static final ModConfigSpec.ConfigValue<String> LOG_LEVEL;

    // Auth
    public static final ModConfigSpec.ConfigValue<String> AUTH_MODE;
    public static final ModConfigSpec.ConfigValue<String> LOGIN_PATH;
    public static final ModConfigSpec.ConfigValue<String> SESSION_PATH;
    public static final ModConfigSpec.ConfigValue<String> REFRESH_CHALLENGE_PATH;
    public static final ModConfigSpec.ConfigValue<String> REFRESH_VERIFY_PATH;
    public static final ModConfigSpec.ConfigValue<String> PROOF_CHALLENGE_PATH;
    public static final ModConfigSpec.ConfigValue<String> GAME_SESSION_PATH;
    public static final ModConfigSpec.ConfigValue<String> RUNTIME_HEARTBEAT_PATH;
    public static final ModConfigSpec.ConfigValue<String> LOGOUT_PATH;
    public static final ModConfigSpec.ConfigValue<String> DEVICES_PATH;
    public static final ModConfigSpec.ConfigValue<String> MACHINE_CLIENT_KIND;
    public static final ModConfigSpec.IntValue PROTOCOL_VERSION;
    public static final ModConfigSpec.ConfigValue<String> PROOF_KEY_ALGORITHM;
    public static final ModConfigSpec.BooleanValue REMEMBER_DEVICE_REQUESTED;
    public static final ModConfigSpec.BooleanValue SECURE_STORAGE_AVAILABLE;
    public static final ModConfigSpec.ConfigValue<String> DEVICE_LABEL;
    public static final ModConfigSpec.ConfigValue<String> PLATFORM;
    public static final ModConfigSpec.ConfigValue<String> HWID_MODE;
    public static final ModConfigSpec.ConfigValue<String> CUSTOM_HWID;
    public static final ModConfigSpec.IntValue ACCESS_TOKEN_REFRESH_THRESHOLD_MINUTES;
    public static final ModConfigSpec.BooleanValue AUTO_LOGIN_ON_START;
    public static final ModConfigSpec.BooleanValue AUTO_REFRESH;
    public static final ModConfigSpec.BooleanValue SHOW_TOKEN_EXPIRY;
    public static final ModConfigSpec.ConfigValue<String> TOKEN_STORAGE;
    public static final ModConfigSpec.ConfigValue<String> TOKEN_FILE_PATH;
    public static final ModConfigSpec.ConfigValue<String> BROWSER_LOGIN_REDIRECT_URI;
    public static final ModConfigSpec.ConfigValue<String> BROWSER_PKCE_START_PATH;
    public static final ModConfigSpec.ConfigValue<String> BROWSER_PKCE_TOKEN_PATH;
    public static final ModConfigSpec.ConfigValue<String> BROWSER_PKCE_CLIENT_ID;
    public static final ModConfigSpec.ConfigValue<String> BROWSER_PKCE_SCOPES;
    public static final ModConfigSpec.ConfigValue<String> TOTP_FIELD;
    public static final ModConfigSpec.BooleanValue AUTO_CREATE_GAME_SESSION;
    public static final ModConfigSpec.ConfigValue<String> GAME_SESSION_PROFILE;

    // Authlib / session / skins
    public static final ModConfigSpec.BooleanValue AUTHLIB_ENABLED;
    public static final ModConfigSpec.BooleanValue AUTHLIB_BRIDGE_ENABLED;
    public static final ModConfigSpec.ConfigValue<String> AUTHLIB_BIND_HOST;
    public static final ModConfigSpec.IntValue AUTHLIB_PORT;
    public static final ModConfigSpec.ConfigValue<String> AUTHLIB_PUBLIC_BASE_URL;
    public static final ModConfigSpec.ConfigValue<String> AUTHLIB_UPSTREAM_URL;
    public static final ModConfigSpec.ConfigValue<String> AUTHLIB_MODE;
    public static final ModConfigSpec.ConfigValue<String> AUTHLIB_INJECTOR_JAR_PATH;
    public static final ModConfigSpec.BooleanValue USE_MIXIN_AUTHLIB_REDIRECT;
    public static final ModConfigSpec.BooleanValue SEND_GML_HEADERS_TO_AUTHLIB;
    public static final ModConfigSpec.ConfigValue<String> GAME_SESSION_CHANNEL_ARG;
    public static final ModConfigSpec.BooleanValue READ_GAME_SESSION_TOKEN_FROM_STDIN;
    public static final ModConfigSpec.ConfigValue<String> SESSION_SERVER_MODE;
    public static final ModConfigSpec.ConfigValue<String> SKIN_SOURCE;
    public static final ModConfigSpec.ConfigValue<String> SKIN_BASE_URL;
    public static final ModConfigSpec.ConfigValue<String> SKIN_CACHE_DIR;
    public static final ModConfigSpec.IntValue SKIN_CACHE_TTL_MINUTES;
    public static final ModConfigSpec.ConfigValue<String> SKIN_FALLBACK;
    public static final ModConfigSpec.BooleanValue CAPE_ENABLED;
    public static final ModConfigSpec.ConfigValue<String> PROFILE_TEXTURES_PATH;
    public static final ModConfigSpec.ConfigValue<String> PROFILE_CAPE_PATH;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> SKIN_DOMAINS;
    public static final ModConfigSpec.ConfigValue<String> FALLBACK_SKIN_URL;
    public static final ModConfigSpec.ConfigValue<String> FALLBACK_CAPE_URL;
    public static final ModConfigSpec.BooleanValue PREFER_GML_SKINS;
    public static final ModConfigSpec.BooleanValue AUTHLIB_ALLOW_NON_LOOPBACK;
    public static final ModConfigSpec.ConfigValue<String> AUTHLIB_KEY_DIR;
    public static final ModConfigSpec.BooleanValue HEARTBEAT_ENABLED;
    public static final ModConfigSpec.BooleanValue REQUIRE_GAME_SESSION;
    public static final ModConfigSpec.ConfigValue<String> SELF_CHECK_STATUS;
    public static final ModConfigSpec.ConfigValue<String> ATTACH_HARDENING_PRESENT;

    // Downloads
    public static final ModConfigSpec.ConfigValue<String> DOWNLOAD_ROOT;
    public static final ModConfigSpec.ConfigValue<String> DEFAULT_MODE;
    public static final ModConfigSpec.ConfigValue<String> DOWNLOAD_PLATFORM;
    public static final ModConfigSpec.BooleanValue STRIP_PROFILE_PREFIX;
    public static final ModConfigSpec.BooleanValue INCLUDE_OPTIONAL;
    public static final ModConfigSpec.BooleanValue INCLUDE_OPTIONAL_DEPENDENCIES;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> INCLUDE_GLOBS;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> EXCLUDE_GLOBS;
    public static final ModConfigSpec.IntValue CONCURRENCY;
    public static final ModConfigSpec.BooleanValue VERIFY_HASHES;
    public static final ModConfigSpec.ConfigValue<String> HASH_ALGORITHM;
    public static final ModConfigSpec.BooleanValue RESUME_DOWNLOADS;
    public static final ModConfigSpec.ConfigValue<String> PART_FILE_SUFFIX;
    public static final ModConfigSpec.BooleanValue ZIP_ENABLED;
    public static final ModConfigSpec.ConfigValue<String> ZIP_COMPRESSION;
    public static final ModConfigSpec.BooleanValue ZIP_KEEP_MANIFEST;
    public static final ModConfigSpec.BooleanValue ZIP_KEEP_REPORT;
    public static final ModConfigSpec.BooleanValue ZIP_KEEP_README;
    public static final ModConfigSpec.BooleanValue DELETE_STAGING_AFTER_ZIP;
    public static final ModConfigSpec.BooleanValue OPEN_FOLDER_AFTER_FINISH;
    public static final ModConfigSpec.BooleanValue KEEP_ZIP;
    public static final ModConfigSpec.IntValue MAX_FILE_SIZE_MB;
    public static final ModConfigSpec.IntValue FREE_SPACE_RESERVE_PERCENT;
    public static final ModConfigSpec.BooleanValue CACHE_ENABLED;
    public static final ModConfigSpec.ConfigValue<String> CACHE_DIR;
    public static final ModConfigSpec.IntValue CACHE_MAX_AGE_MINUTES;
    public static final ModConfigSpec.ConfigValue<String> ZIP_NAME_TEMPLATE;
    public static final ModConfigSpec.BooleanValue VERIFY_CONTENT_LENGTH;

    // UI
    public static final ModConfigSpec.ConfigValue<String> LANGUAGE;
    public static final ModConfigSpec.BooleanValue SHOW_TITLE_BUTTONS;
    public static final ModConfigSpec.BooleanValue SHOW_PACK_TAB;
    public static final ModConfigSpec.BooleanValue COMPACT_MODE;
    public static final ModConfigSpec.BooleanValue CONFIRM_BEFORE_DOWNLOAD;
    public static final ModConfigSpec.BooleanValue CONFIRM_BEFORE_DELETE_STAGING;
    public static final ModConfigSpec.IntValue MAX_VISIBLE_ROWS;
    public static final ModConfigSpec.IntValue ICON_CACHE_SIZE;
    public static final ModConfigSpec.BooleanValue SHOW_DEBUG_SCREEN;

    // Advanced / security
    public static final ModConfigSpec.ConfigValue<String> MANIFEST_SIGNATURE_PUBLIC_KEY;
    public static final ModConfigSpec.BooleanValue REQUIRE_SIGNED_MANIFESTS;
    public static final ModConfigSpec.BooleanValue LOG_RESPONSE_BODIES;
    public static final ModConfigSpec.BooleanValue LIST_JAVA_AGENTS;
    public static final ModConfigSpec.ConfigValue<String> LAST_SERVER_ADDRESS;
    public static final ModConfigSpec.IntValue MAX_HTTP_RESPONSE_MB;
    public static final ModConfigSpec.BooleanValue REDACT_SENSITIVE;
    public static final ModConfigSpec.BooleanValue EXPORT_CONFIG_SECRETS;
    public static final ModConfigSpec.BooleanValue CONFIRM_CONFIG_IMPORT;

    // Presets
    public static final ModConfigSpec.BooleanValue PRESETS_AUTO_UPDATE;
    public static final ModConfigSpec.BooleanValue PRESETS_AUTO_APPLY_UPDATES;
    public static final ModConfigSpec.IntValue PRESETS_UPDATE_INTERVAL_MINUTES;
    public static final ModConfigSpec.BooleanValue PRESETS_INCLUDE_BUILTIN;

    public static final ModConfigSpec SPEC;

    static {
        BASE_URL = str("backend", "baseUrl", DEFAULT_BASE_URL,
                "GML backend root URL. Use https unless you are testing a local deployment.");
        API_V1_PREFIX = str("backend", "apiV1Prefix", "/api/v1/launcher", "Prefix for GML v1 launcher endpoints.");
        API_V2_PREFIX = str("backend", "apiV2Prefix", "/api/v2/launcher", "Prefix for GML v2 catalog/manifest endpoints.");
        CATALOG_MODE = str("backend", "catalogMode", "gml",
                "gml or vestalis. Vestalis loads profiles from /api/v1/profiles and /api/v1/profiles/info.");
        PROFILE_LIST_PATH = str("backend", "profileListPath", "/api/v1/profiles",
                "Vestalis profile list endpoint path or absolute URL.");
        PROFILE_INFO_PATH = str("backend", "profileInfoPath", "/api/v1/profiles/info",
                "Vestalis profile info (file manifest) endpoint path or absolute URL.");
        PROFILE_FILE_PATH = str("backend", "profileFilePath", "/api/v1/file/{sourceId}",
                "Vestalis file download template. Placeholders: {sourceId}, {hash}, {baseUrl}.");
        PROFILE_INFO_OS_TYPE = str("backend", "profileInfoOsType", "3",
                "osType value sent to Vestalis /profiles/info (Windows Launcher sends 3).");
        PROFILE_INFO_OS_ARCHITECTURE = str("backend", "profileInfoOsArchitecture", "64",
                "osArchitecture value sent to Vestalis /profiles/info (64-bit).");
        PROFILE_INFO_RAM_MB = intRange("backend", "profileInfoRamMb", 8192, 512, 1_048_576,
                "ramSize value sent to Vestalis /profiles/info.");
        PROFILE_INFO_WINDOW_WIDTH = intRange("backend", "profileInfoWindowWidth", 900, 1, 16384,
                "windowWidth value sent to Vestalis /profiles/info.");
        PROFILE_INFO_WINDOW_HEIGHT = intRange("backend", "profileInfoWindowHeight", 600, 1, 16384,
                "windowHeight value sent to Vestalis /profiles/info.");
        PROFILE_INFO_FULLSCREEN = bool("backend", "profileInfoFullscreen", false,
                "isFullScreen value sent to Vestalis /profiles/info.");
        LAUNCHER_REVISION = intRange("backend", "launcherRevision", 8, 1, 100000,
                "Value sent in X-GML-Launcher-Revision.");
        LAUNCHER_CHANNEL = str("backend", "launcherChannel", "stable", "Value sent in X-GML-Launcher-Channel.");
        LAUNCHER_VERSION = str("backend", "launcherVersion", "0.0.3.109", "Launcher version sent during login.");
        USER_AGENT = str("backend", "userAgent", DEFAULT_USER_AGENT, "HTTP User-Agent.");
        CUSTOM_HEADERS = stringList("backend", "customHeaders", List.of(),
                "Extra HTTP headers in Name=Value form. Sensitive values are redacted in logs.");
        CUSTOM_QUERY_PARAMS = stringList("backend", "customQueryParams", List.of(),
                "Extra query parameters in key=value form, appended to every API request.");
        CONNECT_TIMEOUT_MS = intRange("backend", "connectTimeoutMs", 10_000, 1000, 120_000, "TCP connect timeout.");
        READ_TIMEOUT_MS = intRange("backend", "readTimeoutMs", 30_000, 1000, 600_000, "Socket read timeout.");
        API_TIMEOUT_MS = intRange("backend", "apiTimeoutMs", 30_000, 1000, 600_000, "Total API request timeout.");
        DOWNLOAD_TIMEOUT_MS = intRange("backend", "downloadTimeoutMs", 180_000, 1000, 3_600_000,
                "Per-request timeout for file downloads.");
        RETRY_COUNT = intRange("backend", "retryCount", 3, 0, 10, "Retries for 429, 5xx and transient network errors.");
        RETRY_BACKOFF_MS = intRange("backend", "retryBackoffMs", 500, 50, 60_000, "Base exponential backoff.");
        MAX_RETRY_AFTER_SECONDS = intRange("backend", "maxRetryAfterSeconds", 120, 0, 3600,
                "Maximum accepted Retry-After delay.");
        PROXY_MODE = str("backend", "proxyMode", "system", "system, none or custom.");
        PROXY_URL = str("backend", "proxyUrl", "", "Custom proxy URL, for example http://127.0.0.1:8080.");
        TLS_MODE = str("backend", "tlsMode", "system", "system, insecure or custom. insecure is for development only.");
        TRUST_STORE_PATH = str("backend", "trustStorePath", "", "PKCS12/JKS trust store for tlsMode=custom.");
        TRUST_STORE_PASSWORD = secret("backend", "trustStorePassword", "", "Trust store password. Never exported.");
        REQUEST_LOG_ENABLED = bool("backend", "requestLogEnabled", true, "Keep a redacted request log for GmlDebugScreen.");
        REQUEST_LOG_REDACT = bool("backend", "requestLogRedact", true, "Redact credentials in the debug log.");
        LOG_LEVEL = str("backend", "logLevel", "info", "Log level for mod messages: error, warn, info, debug, trace.");

        AUTH_MODE = str("auth", "authMode", "password_totp", "password_totp, browser_pkce or token_only.");
        LOGIN_PATH = str("auth", "loginPath", "/api/v1/launcher/auth/login", "Login endpoint path or absolute URL.");
        SESSION_PATH = str("auth", "sessionPath", "/api/v1/launcher/auth/session", "Session endpoint path.");
        REFRESH_CHALLENGE_PATH = str("auth", "refreshChallengePath", "/api/v1/launcher/auth/refresh/challenge",
                "Refresh challenge endpoint.");
        REFRESH_VERIFY_PATH = str("auth", "refreshVerifyPath", "/api/v1/launcher/auth/refresh/verify",
                "Refresh verify endpoint.");
        PROOF_CHALLENGE_PATH = str("auth", "proofChallengePath", "/api/v1/launcher/auth/proof/challenge",
                "Machine proof challenge endpoint.");
        GAME_SESSION_PATH = str("auth", "gameSessionPath", "/api/v1/launcher/auth/game-session",
                "Game session endpoint.");
        RUNTIME_HEARTBEAT_PATH = str("auth", "runtimeHeartbeatPath", "/api/v1/launcher/runtime/heartbeat",
                "Runtime heartbeat endpoint.");
        LOGOUT_PATH = str("auth", "logoutPath", "/api/v1/launcher/auth/logout", "Logout endpoint.");
        DEVICES_PATH = str("auth", "devicesPath", "/api/v1/launcher/auth/devices", "Trusted devices endpoint.");
        MACHINE_CLIENT_KIND = str("auth", "machineClientKind", "GML_LAUNCHER", "Machine client kind.");
        PROTOCOL_VERSION = intRange("auth", "protocolVersion", 1, 1, 1000, "Machine client protocol version.");
        PROOF_KEY_ALGORITHM = str("auth", "proofKeyAlgorithm", "ED25519", "Machine proof key algorithm. Fixed to ED25519.");
        REMEMBER_DEVICE_REQUESTED = bool("auth", "rememberDeviceRequested", false, "Request a trusted device on login.");
        SECURE_STORAGE_AVAILABLE = bool("auth", "secureStorageAvailable", true, "Advertise secure token storage to the backend.");
        DEVICE_LABEL = str("auth", "deviceLabel", "DESKTOP", "Human readable device label.");
        PLATFORM = str("auth", "platform", "auto", "auto, windows-x64, linux-x64, macos-x64 or macos-arm64.");
        HWID_MODE = str("auth", "hwidMode", "real",
                "real, random, custom, disabled or vestalis (reuses Vestalis device.dat / stable <hex>-<hex>).");
        CUSTOM_HWID = secret("auth", "customHwid", "", "HWID used when hwidMode=custom. Never exported by default.");
        ACCESS_TOKEN_REFRESH_THRESHOLD_MINUTES = intRange("auth", "accessTokenRefreshThresholdMinutes", 5, 0, 1440,
                "Refresh an access token this many minutes before it expires.");
        AUTO_LOGIN_ON_START = bool("auth", "autoLoginOnStart", true, "Restore a saved session when the client starts.");
        AUTO_REFRESH = bool("auth", "autoRefresh", true, "Refresh tokens automatically before expiry.");
        SHOW_TOKEN_EXPIRY = bool("auth", "showTokenExpiry", true, "Show token expiry in the login screen.");
        TOKEN_STORAGE = str("auth", "tokenStorage", "file", "memory, file or keychain. keychain falls back to a protected file.");
        TOKEN_FILE_PATH = str("auth", "tokenFilePath", "config/gmlgetout/session.json", "Token store path. Relative to the game directory.");
        BROWSER_LOGIN_REDIRECT_URI = str("auth", "browserLoginRedirectUri", "http://127.0.0.1:8765/gmlgetout/callback",
                "Loopback redirect URI for browser PKCE login.");
        BROWSER_PKCE_START_PATH = str("auth", "browserPkceStartPath", "/api/v1/launcher/auth/browser/start",
                "Browser login start endpoint.");
        BROWSER_PKCE_TOKEN_PATH = str("auth", "browserPkceTokenPath", "/api/v1/launcher/auth/browser/token",
                "Browser login code exchange endpoint.");
        BROWSER_PKCE_CLIENT_ID = str("auth", "browserPkceClientId", "gmlgetout", "OAuth client id for browser login.");
        BROWSER_PKCE_SCOPES = str("auth", "browserPkceScopes", "openid profile gml.launcher", "Requested OAuth scopes.");
        TOTP_FIELD = str("auth", "totpField", "totp", "Which login field receives the 2FA code: totp, twoFactorCode or both.");
        AUTO_CREATE_GAME_SESSION = bool("auth", "autoCreateGameSession", true,
                "Create a game session after restoring a login.");
        GAME_SESSION_PROFILE = str("auth", "gameSessionProfile", "",
                "Profile slug used for game sessions. Empty selects the first enabled profile.");

        AUTHLIB_ENABLED = bool("authlib", "authlibEnabled", true, "Enable the built-in authlib bridge.");
        AUTHLIB_BRIDGE_ENABLED = bool("authlib", "authlibBridgeEnabled", true, "Start the local HTTP authlib bridge.");
        AUTHLIB_BIND_HOST = str("authlib", "authlibBindHost", "127.0.0.1", "Bridge bind address. Non-loopback requires an explicit override.");
        AUTHLIB_PORT = intRange("authlib", "authlibPort", 0, 0, 65535, "Bridge port. 0 selects a free port.");
        AUTHLIB_PUBLIC_BASE_URL = str("authlib", "authlibPublicBaseUrl", "", "Optional public URL for the bridge (for cache/artwork routing).");
        AUTHLIB_UPSTREAM_URL = str("authlib", "authlibUpstreamUrl", DEFAULT_UPSTREAM, "GML authlib upstream base URL.");
        AUTHLIB_MODE = str("authlib", "authlibMode", "proxy", "proxy, local or disabled.");
        AUTHLIB_INJECTOR_JAR_PATH = str("authlib", "authlibInjectorJarPath", "", "Optional authlib-injector jar for the javaagent fallback.");
        USE_MIXIN_AUTHLIB_REDIRECT = bool("authlib", "useMixinAuthlibRedirect", true, "Redirect authlib to the bridge via Mixin.");
        SEND_GML_HEADERS_TO_AUTHLIB = bool("authlib", "sendGmlHeadersToAuthlib", true, "Send GML Bearer/HWID headers to the authlib upstream.");
        GAME_SESSION_CHANNEL_ARG = str("authlib", "gameSessionChannelArg", "--gml-session-channel", "Launcher argument used for the session channel.");
        READ_GAME_SESSION_TOKEN_FROM_STDIN = bool("authlib", "readGameSessionTokenFromStdin", true,
                "Read a game-session token from stdin when the channel argument is present.");
        SESSION_SERVER_MODE = str("authlib", "sessionServerMode", "proxy", "proxy or local session server behavior.");
        SKIN_SOURCE = str("authlib", "skinSource", "gml", "gml, mojang, custom or none.");
        SKIN_BASE_URL = str("authlib", "skinBaseUrl", "", "Optional media base URL override.");
        SKIN_CACHE_DIR = str("authlib", "skinCacheDir", "config/gmlgetout/skins", "Skin cache directory, relative to the game directory.");
        SKIN_CACHE_TTL_MINUTES = intRange("authlib", "skinCacheTtlMinutes", 1440, 1, 100000, "Skin cache lifetime.");
        SKIN_FALLBACK = str("authlib", "skinFallback", "none", "none, default or custom. default uses the vanilla default skin.");
        CAPE_ENABLED = bool("authlib", "capeEnabled", true, "Resolve capes from GML.");
        PROFILE_TEXTURES_PATH = str("authlib", "profileTexturesPath", DEFAULT_TEXTS,
                "Skin endpoint template. Placeholders: {uuid}, {slug}, {name}.");
        PROFILE_CAPE_PATH = str("authlib", "profileCapePath", DEFAULT_CAPE, "Cape endpoint template.");
        SKIN_DOMAINS = stringList("authlib", "skinDomains", List.of(), "Additional domains allowed for skin textures.");
        FALLBACK_SKIN_URL = str("authlib", "fallbackSkinUrl", "", "Public fallback skin URL. Empty disables the fallback texture.");
        FALLBACK_CAPE_URL = str("authlib", "fallbackCapeUrl", "", "Public fallback cape URL.");
        PREFER_GML_SKINS = bool("authlib", "preferGmlSkins", false, "Replace textures supplied by the authlib upstream with GML media.");
        AUTHLIB_ALLOW_NON_LOOPBACK = bool("authlib", "authlibAllowNonLoopback", false,
                "Allow binding the bridge to a non-loopback address. This exposes tokens to the network. Restart required.");
        AUTHLIB_KEY_DIR = str("authlib", "authlibKeyDir", "config/gmlgetout/authlib", "Directory for the local texture signing RSA key.");
        HEARTBEAT_ENABLED = bool("authlib", "heartbeatEnabled", true, "Send runtime heartbeats while a game session is active.");
        REQUIRE_GAME_SESSION = bool("authlib", "requireGameSession", true,
                "Require a GML game session for authlib join. Disable for deployments that use the access token directly (for example Vestalis).");
        SELF_CHECK_STATUS = str("authlib", "selfCheckStatus", "unknown", "Self-check status value sent in runtime posture.");
        ATTACH_HARDENING_PRESENT = str("authlib", "attachHardeningPresent", "auto", "auto, true or false for the runtime posture.");

        DOWNLOAD_ROOT = str("downloads", "downloadRoot", Platform.defaultDownloadRoot().toString(),
                "All downloads must be inside this directory. Defaults to an external folder, never .minecraft.");
        DEFAULT_MODE = str("downloads", "defaultMode", "mods-only", "mods-only, profile-only, full-manifest, missing-only or selected-files.");
        DOWNLOAD_PLATFORM = str("downloads", "platform", "auto", "auto, windows-x64, linux-x64, macos-x64 or macos-arm64.");
        STRIP_PROFILE_PREFIX = bool("downloads", "stripProfilePrefix", true,
                "Strip data/profiles/<slug>/ from output paths so the folder can replace a game directory.");
        INCLUDE_OPTIONAL = bool("downloads", "includeOptional", true, "Include enabled optional components.");
        INCLUDE_OPTIONAL_DEPENDENCIES = bool("downloads", "includeOptionalDependencies", true, "Include dependencies of optional components.");
        INCLUDE_GLOBS = stringList("downloads", "includeGlobs", List.of(), "Only matching relative paths are downloaded. Empty means all.");
        EXCLUDE_GLOBS = stringList("downloads", "excludeGlobs", List.of(), "Relative paths excluded from downloads.");
        CONCURRENCY = intRange("downloads", "concurrency", 8, 1, 32, "Parallel file downloads.");
        VERIFY_HASHES = bool("downloads", "verifyHashes", true, "Verify manifest hashes after download.");
        HASH_ALGORITHM = str("downloads", "hashAlgorithm", "blake3-256",
                "blake3-256, sha-256, sha-1 or disabled. Vestalis manifests use sha-1.");
        RESUME_DOWNLOADS = bool("downloads", "resumeDownloads", true, "Resume incomplete .part files using Range requests.");
        PART_FILE_SUFFIX = str("downloads", "partFileSuffix", ".part", "Suffix for incomplete downloads.");
        ZIP_ENABLED = bool("downloads", "zipEnabled", true, "Create a ZIP after downloading.");
        ZIP_COMPRESSION = str("downloads", "zipCompression", "deflate", "deflate or store.");
        ZIP_KEEP_MANIFEST = bool("downloads", "zipKeepManifest", true, "Include manifest.json in the ZIP.");
        ZIP_KEEP_REPORT = bool("downloads", "zipKeepReport", true, "Include download-report.json in the ZIP.");
        ZIP_KEEP_README = bool("downloads", "zipKeepReadme", true, "Include README.txt in the ZIP.");
        DELETE_STAGING_AFTER_ZIP = bool("downloads", "deleteStagingAfterZip", false,
                "Delete staging contents after a successful ZIP. The ZIP is never deleted by this option.");
        OPEN_FOLDER_AFTER_FINISH = bool("downloads", "openFolderAfterFinish", true, "Open the download folder when finished.");
        KEEP_ZIP = bool("downloads", "keepZip", true, "Keep the ZIP after cleanup.");
        MAX_FILE_SIZE_MB = intRange("downloads", "maxFileSizeMb", 0, 0, 1_048_576,
                "Reject files larger than this. 0 disables the limit.");
        FREE_SPACE_RESERVE_PERCENT = intRange("downloads", "freeSpaceReservePercent", 10, 0, 100,
                "Free space reserve checked before downloading.");
        CACHE_ENABLED = bool("downloads", "cacheEnabled", true, "Cache catalog/manifest responses on disk.");
        CACHE_DIR = str("downloads", "cacheDir", "config/gmlgetout/cache", "Cache directory, relative to the game directory.");
        CACHE_MAX_AGE_MINUTES = intRange("downloads", "cacheMaxAgeMinutes", 60, 1, 100000, "Maximum stale cache fallback age.");
        ZIP_NAME_TEMPLATE = str("downloads", "zipNameTemplate", "{profile}-{revision}-{platform}.zip", "ZIP name template.");
        VERIFY_CONTENT_LENGTH = bool("downloads", "verifyContentLength", true, "Reject responses whose Content-Length differs from the manifest.");

        LANGUAGE = str("ui", "language", "auto", "auto, en_us or ru_ru.");
        SHOW_TITLE_BUTTONS = bool("ui", "showTitleButtons", true, "Show GML buttons on the title screen.");
        SHOW_PACK_TAB = bool("ui", "showPackTab", true, "Show the pack tab.");
        COMPACT_MODE = bool("ui", "compactMode", false, "Compact list rows.");
        CONFIRM_BEFORE_DOWNLOAD = bool("ui", "confirmBeforeDownload", true, "Ask before starting a download.");
        CONFIRM_BEFORE_DELETE_STAGING = bool("ui", "confirmBeforeDeleteStaging", true, "Ask before deleting staging contents.");
        MAX_VISIBLE_ROWS = intRange("ui", "maxVisibleRows", 12, 3, 100, "Rows visible in selection lists.");
        ICON_CACHE_SIZE = intRange("ui", "iconCacheSize", 64, 0, 512, "Number of mod icons kept in memory.");
        SHOW_DEBUG_SCREEN = bool("ui", "showDebugScreen", false, "Show the debug screen in the settings menu.");

        MANIFEST_SIGNATURE_PUBLIC_KEY = str("advanced", "manifestSignaturePublicKey", "",
                "Optional base64url Ed25519 manifest signing key. Signature verification is disabled while empty.");
        REQUIRE_SIGNED_MANIFESTS = bool("advanced", "requireSignedManifests", false,
                "Refuse manifests without a signature when a signing key is configured.");
        LOG_RESPONSE_BODIES = bool("advanced", "logResponseBodies", false,
                "Store redacted response bodies in the in-memory debug log.");
        LIST_JAVA_AGENTS = bool("advanced", "listJavaAgents", true, "Report undeclared -javaagent entries in runtime posture.");
        LAST_SERVER_ADDRESS = str("advanced", "lastServerAddress", "", "Last GML server address used for quick connect.");
        MAX_HTTP_RESPONSE_MB = intRange("advanced", "maxHttpResponseMb", 32, 1, 1024, "Maximum buffered JSON response size.");
        REDACT_SENSITIVE = bool("security", "redactSensitive", true, "Redact credentials everywhere. Disabling this is unsafe.");
        EXPORT_CONFIG_SECRETS = bool("security", "exportConfigSecrets", false, "Include secrets in JSON config export.");
        CONFIRM_CONFIG_IMPORT = bool("security", "confirmConfigImport", true, "Ask before importing a config JSON.");

        PRESETS_AUTO_UPDATE = bool("presets", "autoUpdate", true,
                "Check GitHub/raw preset sources for updates in the background.");
        PRESETS_AUTO_APPLY_UPDATES = bool("presets", "autoApplyUpdates", false,
                "Automatically re-apply an updated remote preset when it is the active preset. Off by default.");
        PRESETS_UPDATE_INTERVAL_MINUTES = intRange("presets", "updateIntervalMinutes", 360, 5, 100000,
                "Minimum time between automatic preset update checks.");
        PRESETS_INCLUDE_BUILTIN = bool("presets", "includeBuiltin", true,
                "Show the presets embedded in the mod jar. Users can replace them with their own built-in preset.");

        SPEC = BUILDER.build();
    }

    private GmlBridgeConfig() {
    }

    // ------------------------------------------------------------------ builders

    private static ModConfigSpec.ConfigValue<String> str(String section, String key, String defaultValue, String comment) {
        BUILDER.push(section);
        BUILDER.comment(comment);
        ModConfigSpec.ConfigValue<String> value = BUILDER.define(key, defaultValue);
        BUILDER.pop();
        ENTRIES.add(new ConfigEntry(section, key, value, defaultValue, ConfigEntry.Kind.STRING, comment, false, 0, 0));
        return value;
    }

    private static ModConfigSpec.ConfigValue<String> secret(String section, String key, String defaultValue, String comment) {
        BUILDER.push(section);
        BUILDER.comment(comment);
        ModConfigSpec.ConfigValue<String> value = BUILDER.define(key, defaultValue);
        BUILDER.pop();
        ENTRIES.add(new ConfigEntry(section, key, value, defaultValue, ConfigEntry.Kind.SECRET, comment, true, 0, 0));
        return value;
    }

    private static ModConfigSpec.BooleanValue bool(String section, String key, boolean defaultValue, String comment) {
        BUILDER.push(section);
        BUILDER.comment(comment);
        ModConfigSpec.BooleanValue value = BUILDER.define(key, defaultValue);
        BUILDER.pop();
        ENTRIES.add(new ConfigEntry(section, key, value, defaultValue, ConfigEntry.Kind.BOOLEAN, comment, false, 0, 0));
        return value;
    }

    private static ModConfigSpec.IntValue intRange(String section, String key, int defaultValue, int min, int max,
                                                   String comment) {
        BUILDER.push(section);
        BUILDER.comment(comment);
        ModConfigSpec.IntValue value = BUILDER.defineInRange(key, defaultValue, min, max);
        BUILDER.pop();
        ENTRIES.add(new ConfigEntry(section, key, value, defaultValue, ConfigEntry.Kind.INTEGER, comment, false, min, max));
        return value;
    }

    @SuppressWarnings("deprecation")
    private static ModConfigSpec.ConfigValue<List<? extends String>> stringList(String section, String key,
                                                                                 List<String> defaultValue,
                                                                                 String comment) {
        BUILDER.push(section);
        BUILDER.comment(comment);
        ModConfigSpec.ConfigValue<List<? extends String>> value = BUILDER.defineListAllowEmpty(key, defaultValue,
                o -> o instanceof String string && string.length() <= 8192);
        BUILDER.pop();
        ENTRIES.add(new ConfigEntry(section, key, value, List.copyOf(defaultValue), ConfigEntry.Kind.LIST, comment,
                false, 0, 0));
        return value;
    }

    // ------------------------------------------------------------------ runtime accessors

    public static List<ConfigEntry> entries() {
        return List.copyOf(ENTRIES);
    }

    public static List<ConfigEntry> entries(String section) {
        return ENTRIES.stream().filter(e -> e.section().equals(section)).toList();
    }

    public static String baseUrl() {
        return ConfigValidator.sanitizeBaseUrl(BASE_URL.get(), "");
    }

    public static String apiV1Prefix() {
        return ConfigValidator.sanitizePath(API_V1_PREFIX.get(), "/api/v1/launcher");
    }

    public static String apiV2Prefix() {
        return ConfigValidator.sanitizePath(API_V2_PREFIX.get(), "/api/v2/launcher");
    }

    public static String catalogMode() {
        String value = CATALOG_MODE.get();
        return value != null && value.trim().equalsIgnoreCase("vestalis") ? "vestalis" : "gml";
    }

    public static String authMode() {
        String value = AUTH_MODE.get();
        return ConfigValidator.isOneOf(value, "password_totp", "browser_pkce", "token_only")
                ? value.toLowerCase(Locale.ROOT) : "password_totp";
    }

    public static String hwidMode() {
        String value = HWID_MODE.get();
        return ConfigValidator.isOneOf(value, "real", "random", "custom", "disabled", "vestalis")
                ? value.toLowerCase(Locale.ROOT) : "real";
    }

    public static String platformConfig() {
        String value = PLATFORM.get();
        return ConfigValidator.isOneOf(value, "auto", "windows-x64", "linux-x64", "macos-x64", "macos-arm64")
                ? value.toLowerCase(Locale.ROOT) : "auto";
    }

    public static Platform platform() {
        return Platform.parse(platformConfig());
    }

    public static Platform downloadPlatform() {
        String value = DOWNLOAD_PLATFORM.get();
        return Platform.parse(value);
    }

    public static String proxyMode() {
        String value = PROXY_MODE.get();
        return ConfigValidator.isOneOf(value, "system", "none", "custom") ? value.toLowerCase(Locale.ROOT) : "system";
    }

    public static String tlsMode() {
        String value = TLS_MODE.get();
        return ConfigValidator.isOneOf(value, "system", "insecure", "custom") ? value.toLowerCase(Locale.ROOT) : "system";
    }

    public static String authlibMode() {
        String value = AUTHLIB_MODE.get();
        return ConfigValidator.isOneOf(value, "proxy", "local", "disabled") ? value.toLowerCase(Locale.ROOT) : "proxy";
    }

    public static String tokenStorage() {
        String value = TOKEN_STORAGE.get();
        return ConfigValidator.isOneOf(value, "memory", "file", "keychain") ? value.toLowerCase(Locale.ROOT) : "file";
    }

    public static String skinSource() {
        String value = SKIN_SOURCE.get();
        return ConfigValidator.isOneOf(value, "gml", "mojang", "custom", "none") ? value.toLowerCase(Locale.ROOT) : "gml";
    }

    public static String hashAlgorithm() {
        return HASH_ALGORITHM.get();
    }

    public static String zipCompression() {
        String value = ZIP_COMPRESSION.get();
        return value != null && value.equalsIgnoreCase("store") ? "store" : "deflate";
    }

    public static String downloadMode() {
        String value = DEFAULT_MODE.get();
        return ConfigValidator.isOneOf(value, "mods-only", "profile-only", "full-manifest", "missing-only", "selected-files")
                ? value.toLowerCase(Locale.ROOT) : "mods-only";
    }

    public static String language() {
        String value = LANGUAGE.get();
        return ConfigValidator.isOneOf(value, "auto", "en_us", "ru_ru") ? value.toLowerCase(Locale.ROOT) : "auto";
    }

    public static Map<String, String> customHeaders() {
        return parsePairs(CUSTOM_HEADERS.get());
    }

    public static Map<String, String> customQueryParams() {
        return parsePairs(CUSTOM_QUERY_PARAMS.get());
    }

    public static List<String> includeGlobs() {
        return toStringList(INCLUDE_GLOBS.get());
    }

    public static List<String> excludeGlobs() {
        return toStringList(EXCLUDE_GLOBS.get());
    }

    public static List<String> skinDomains() {
        return toStringList(SKIN_DOMAINS.get());
    }

    private static Map<String, String> parsePairs(List<? extends String> values) {
        Map<String, String> result = new LinkedHashMap<>();
        if (values == null) {
            return result;
        }
        for (String raw : values) {
            if (raw == null) {
                continue;
            }
            int index = raw.indexOf('=');
            if (index <= 0) {
                index = raw.indexOf(':');
            }
            if (index <= 0 || index == raw.length() - 1) {
                continue;
            }
            String key = raw.substring(0, index).trim();
            String value = raw.substring(index + 1).trim();
            if (!key.isEmpty()) {
                result.put(key, value);
            }
        }
        return result;
    }

    private static List<String> toStringList(List<? extends String> values) {
        if (values == null) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                result.add(value.trim());
            }
        }
        return List.copyOf(result);
    }

    public static Path gameDir() {
        try {
            return FMLPaths.GAMEDIR.get();
        } catch (Throwable ignored) {
            return Path.of(System.getProperty("user.dir", "."));
        }
    }

    public static Path configDir() {
        return gameDir().resolve("config").resolve("gmlgetout");
    }

    public static Path resolveGamePath(String raw, String fallback) {
        String value = raw == null || raw.isBlank() ? fallback : raw.trim();
        value = expand(value);
        Path path = Path.of(value);
        if (path.isAbsolute()) {
            return path.normalize();
        }
        return gameDir().resolve(path).normalize();
    }

    public static String expand(String value) {
        if (value == null) {
            return "";
        }
        String result = value.replace("${gameDir}", gameDir().toString());
        String home = System.getProperty("user.home", ".");
        result = result.replace("%APPDATA%", System.getenv().getOrDefault("APPDATA", home + "\\AppData\\Roaming"));
        result = result.replace("%LOCALAPPDATA%", System.getenv().getOrDefault("LOCALAPPDATA", home + "\\AppData\\Local"));
        result = result.replace("%USERPROFILE%", System.getenv().getOrDefault("USERPROFILE", home));
        if (result.equals("~")) {
            result = home;
        } else if (result.startsWith("~/") || result.startsWith("~\\")) {
            result = home + result.substring(1);
        }
        return result;
    }

    public static Path tokenFile() {
        return resolveGamePath(TOKEN_FILE_PATH.get(), "config/gmlgetout/session.json");
    }

    public static Path downloadRoot() {
        return resolveGamePath(DOWNLOAD_ROOT.get(), Platform.defaultDownloadRoot().toString());
    }

    public static Path skinCacheDir() {
        return resolveGamePath(SKIN_CACHE_DIR.get(), "config/gmlgetout/skins");
    }

    public static Path cacheDir() {
        return resolveGamePath(CACHE_DIR.get(), "config/gmlgetout/cache");
    }

    public static Path authlibKeyDir() {
        return resolveGamePath(AUTHLIB_KEY_DIR.get(), "config/gmlgetout/authlib");
    }

    public static Path presetsDir() {
        return configDir().resolve("presets");
    }

    public static Path remotePresetsDir() {
        return presetsDir().resolve("remote");
    }

    public static Path packetsFile() {
        return configDir().resolve(PacketRules.FILE_NAME);
    }

    public static Path bootstrapFile() {
        return gameDir().resolve("config").resolve("gmlgetout-bootstrap.properties");
    }

    /**
     * Writes the small subset needed by the Mixin plugin before NeoForge starts. No secrets are written.
     */
    public static void writeBootstrap() {
        Properties properties = new Properties();
        properties.setProperty("authlibEnabled", String.valueOf(AUTHLIB_ENABLED.get()));
        properties.setProperty("authlibBridgeEnabled", String.valueOf(AUTHLIB_BRIDGE_ENABLED.get()));
        properties.setProperty("authlibBindHost", AUTHLIB_BIND_HOST.get());
        properties.setProperty("authlibPort", String.valueOf(AUTHLIB_PORT.get()));
        properties.setProperty("authlibMode", authlibMode());
        properties.setProperty("useMixinAuthlibRedirect", String.valueOf(USE_MIXIN_AUTHLIB_REDIRECT.get()));
        properties.setProperty("authlibUpstreamUrl", AUTHLIB_UPSTREAM_URL.get());
        properties.setProperty("authlibKeyDir", authlibKeyDir().toString());
        properties.setProperty("authlibAllowNonLoopback", String.valueOf(AUTHLIB_ALLOW_NON_LOOPBACK.get()));
        properties.setProperty("baseUrl", baseUrl());
        properties.setProperty("skinDomains", String.join(",", skinDomains()));
        properties.setProperty("requestLogRedact", String.valueOf(REQUEST_LOG_REDACT.get()));
        Path file = bootstrapFile();
        try {
            Files.createDirectories(file.getParent());
            try (java.io.OutputStream output = Files.newOutputStream(file)) {
                properties.store(output, "GML: Get Out! early bootstrap. Generated file, do not edit while the game is running.");
            }
            ru.gml.gmlgetout.util.SecureFiles.restrictToOwner(file);
        } catch (IOException e) {
            LOG.warn("Unable to write early authlib bootstrap config: {}", e.getMessage());
        }
    }

    public static String modVersion() {
        String version = GmlBridgeMod.VERSION;
        return version == null || version.isBlank() ? "1.1.0" : version;
    }
}
