# GML Bridge (gmlbridge)

Client-only NeoForge 21.1 mod for **approved** GML servers. It provides:

- GML v2 sign-in with password + TOTP (and access-token sign-in);
- machine-proof refresh with Ed25519;
- a local authlib-injector-compatible bridge so vanilla Minecraft uses GML authlib;
- GML skins/capes with disk cache and signed textures properties;
- profile catalog / manifest inspection, local mod comparison and optional components;
- server pack downloads into an external folder, BLAKE3 verification and atomic ZIP packaging.

**Only use this mod on servers whose owner explicitly allows an alternative client.** It does not
bypass anti-cheat, bans, server restrictions, or another account's authorization.

---

## Requirements

| Component | Version |
|---|---|
| Minecraft | 1.21.1 |
| NeoForge | 21.1.259 (21.1.x compatible) |
| Java | 21 |
| Gradle | 9.8.2 (wrapper) |
| UI | vanilla screens only; Cloth Config not required |

## Build and run

```bat
.\gradlew.bat build
.\gradlew.bat runClient
```

The development client enables `mixin.debug.export=true` and writes exported mixin classes to the
run directory when mixins are applied. `./gradlew build` also runs the unit and mock-HTTP integration tests.

The built mod is in `build/libs/gmlbridge-1.0.0.jar`. The BLAKE3 implementation
(`io.github.rctcwyvrn:blake3:1.3`) is embedded with Jar-in-Jar.

---

## Project layout

```text
src/main/java/ru/gml/gmlbridge/
  GmlBridgeMod.java                 mod entry point
  GmlBridge.java                    client service graph
  client/GmlBridgeClient.java       client setup/events
  client/GmlMainMenuIntegration.java title screen buttons
  config/GmlBridgeConfig.java       ModConfigSpec (gmlbridge-client.toml)
  config/ConfigEntry.java           settings-screen metadata
  config/ConfigIO.java              JSON export/import
  config/ConfigScreen.java          settings screen alias
  api/GmlEndpoints.java             every URL/header builder
  api/GmlApiClient.java             async HTTP, retry, 401 refresh, request log
  api/GmlModels.java                GML Gson models
  api/RetryPolicy.java              testable 429/5xx backoff
  api/RequestLog.java               in-memory redacted debug log
  auth/ProofKeys.java               Ed25519 seed/sign/verify
  auth/TokenStore.java              memory/file/DPAPI token storage
  auth/GmlAuthService.java          login/session/refresh/logout
  auth/SessionManager.java          game-session + heartbeat
  auth/MachineIdentity.java         HWID/fingerprint/agents
  auth/GmlSessionChannel.java       --gml-session-channel reader
  authlib/AuthlibBridgeServer.java  local authlib HTTP server
  authlib/YggdrasilProxy.java       Yggdrasil proxy to GML
  authlib/LocalYggdrasil.java       safe local Yggdrasil mode
  authlib/SkinService.java          skin/cape media + cache
  authlib/TextureSigner.java        local RSA textures signing key
  pack/ManifestService.java         catalog/manifest cache
  pack/ModCatalogService.java       mod names/links/icons
  pack/PackComparator.java          pure manifest/local comparison
  pack/PackDownloadService.java     concurrent resumable downloads
  pack/ZipPackager.java             atomic ZIP writer
  pack/PathSafety.java              path traversal/ZIP-slip guards
  pack/OptionalSelectionStore.java  optional-selection.v2.json + .disabled
  pack/LocalPackScanner.java        local mod scan
  pack/GameInstaller.java           install missing mods into game/mods
  pack/JavaRuntimeService.java      optional runtime inspection/download
  mixin/MixinPlugin.java            early bridge bootstrap
  mixin/BridgeBootstrap.java        starts the early forwarder
  mixin/EarlyAuthlibForwarder.java  cross-classloader request relay
  mixin/BridgeState.java            early state
  mixin/YggdrasilEnvironmentMixin.java
  mixin/MinecraftSessionServiceMixin.java
  ui/...                            GmlLoginScreen, GmlPackScreen,
                                    GmlDownloadScreen, GmlSettingsScreen,
                                    GmlDebugScreen, GmlServerScreen
src/main/resources/
  META-INF/neoforge.mods.toml
  pack.mcmeta
  gmlbridge.mixins.json
  gmlbridge.png
  assets/gmlbridge/lang/en_us.json
  assets/gmlbridge/lang/ru_ru.json
  assets/gmlbridge/icon.png
```

---

## API contract used

All paths are overrideable in `gmlbridge-client.toml` and in the settings screen. Defaults:

| Method | Path | Purpose |
|---|---|---|
| POST | `/api/v1/launcher/auth/login` | password/TOTP or access-token login |
| GET | `/api/v1/launcher/auth/session` | session info |
| POST | `/api/v1/launcher/auth/refresh/challenge` | refresh proof challenge |
| POST | `/api/v1/launcher/auth/refresh/verify` | signed refresh |
| POST | `/api/v1/launcher/auth/proof/challenge` | game-session/heartbeat proof |
| POST | `/api/v1/launcher/auth/game-session` | game session token/posture |
| POST | `/api/v1/launcher/runtime/heartbeat` | runtime heartbeat |
| POST | `/api/v1/launcher/auth/logout` | best-effort logout |
| GET | `/api/v2/launcher/profiles/catalog?artwork=1` | profile catalog |
| GET | `/api/v2/launcher/profiles/{slug}/manifest` | profile manifest |
| GET | `/api/v2/launcher/profiles/{slug}/java-runtimes/manifest` | Java runtime policy |
| GET | `/api/v2/launcher/profiles/{slug}/files/{sourceId}` | binary file stream |
| GET | `/api/v2/launcher/profiles/{slug}/artwork/{revision}/{role}/{hash}` | artwork |
| GET | `/api/v2/launcher/profiles/{slug}/mod-catalog/icons/{sourceId}` | mod icon |
| GET | `/api/v1/integrations/authlib/minecraft/...` | GML authlib upstream |

Default headers: `Authorization: Bearer ...`, `X-HWID`, `X-GML-Launcher-Revision: 8`,
`X-GML-Launcher-Channel: stable`, `X-GML-Launcher-Rid: win-x64|linux-x64|osx-x64|osx-arm64`,
`Content-Type: application/json`, configured `User-Agent`.

Error envelope fields (`errorCode`, `message`, `retryAfterSeconds`, `traceId`, `details`) are parsed, shown
to the user, and `Retry-After`/exponential backoff is applied. A 401 on an authenticated API request triggers
one refresh attempt; failed refresh clears the local session.

### Machine proof

The canonical string is built exactly as:

```text
gml-machine-client-proof-v1
{challengeId}
{purpose}
{METHOD}
{path}
{bodySha256Hex}
{sessionId}
GML_LAUNCHER
```

with `\n` separators and no trailing newline. Ed25519 seed is 32 bytes; the public key is unpadded
base64url. `VerifyBodySha256Hex` is the SHA-256 hex of the exact JSON body sent to refresh verify.

### Runtime posture

`LockedContentDigest` is BLAKE3 over canonical JSON containing manifest files sorted by path
(`path,size,hash,hashAlgorithm,policy,optionalId,scopeId`) and sorted `cleanupProtection` lists.
`RuntimePostureDigest` is BLAKE3 over:

```text
{ManifestId}\n{LauncherRevision}\n{LauncherChannel}\n{LauncherRid}\n{SelfCheckStatus}\n
{JvmArgsDigest}\n{ClasspathDigest}\n{AuthlibDigest}\n{LockedContentDigest}
```

(Joined by actual newlines; see `SessionManager.buildPosture`.)

---

## Authlib bridge: why Mixins are required

Minecraft creates `YggdrasilAuthenticationService` and its session service **inside the Minecraft
constructor, before NeoForge mod loading**. A mod cannot change the authlib URLs at that point by simply
editing a config value.

The bridge therefore starts even earlier:

1. `MixinPlugin.onLoad()` runs before Minecraft constructs authlib.
2. It reads `config/gmlbridge-bootstrap.properties` (generated by the config screen; no secrets).
3. It starts a tiny `EarlyAuthlibForwarder` in the early Mixin class loader and sets
   `minecraft.api.env=properties`, `minecraft.api.session.host`, and `minecraft.api.services.host`.
   The forwarder has no mod state; it relays to the functional bridge through the
   `gmlbridge.authlib.target` system property. This is required because the Mixin class loader and the
   NeoForge mod class loader do not share static objects.
4. `YggdrasilEnvironmentMixin` also returns the bridge `Environment` as a second guard.
5. `MinecraftSessionServiceMixin` returns `UserApiService.OFFLINE` so Mojang user-attribute calls do not
   leak the GML token and multiplayer remains allowed.
6. Once NeoForge is ready, `GmlBridge` starts the functional `AuthlibBridgeServer` at the configured port,
   attaches the real API/skin/token context, and publishes its URL for the forwarder.

Authlib's session server paths become `http://127.0.0.1:<port>/sessionserver/...`, which the bridge proxies
to the GML upstream with the current game-session (or access) token. The bridge is started before the first
server join; no session replacement is attempted after joining a world.

The bridge is loopback-only by default. Binding to a non-loopback address requires
`authlibAllowNonLoopback=true`; that exposes the token-bearing bridge to the network and is strongly
discouraged.

### Fallback (authlib-injector)

If `useMixinAuthlibRedirect=false`, the mod does not redirect authlib and does not apply the mixin.
Start the game with a javaagent as a fallback:

```text
-javaagent:C:\path\to\authlib-injector.jar=http://127.0.0.1:8765
```

Set `authlibPort` to a fixed port (8765 above) instead of `0`, and configure the injector URL to match the
bridge base URL shown in `GML: Server`. A javaagent cannot be added to an already-running JVM; the client
must be restarted. The UI warns when the agent is missing.

`authlibMode`:

- `proxy` â€” forward Yggdrasil calls to the GML authlib integration (default);
- `local` â€” accept only the currently signed-in GML session, implement local join/hasJoined/profile;
- `disabled` â€” return Yggdrasil errors.

`X-GML-Launcher-*` and `X-HWID` can be sent to authlib with `sendGmlHeadersToAuthlib=true`.

---

## Skins and capes

`SkinService` reads the GML profile media endpoint (`profileTexturesPath`, default
`/api/v2/launcher/profile/media/skin/{uuid}`), supports JSON responses (`skinUrl`, `capeUrl`, `skinModel`,
or a base64 `textures` value) and image responses, caches metadata/images under `skinCacheDir`, and signs a
`textures` property with a locally generated RSA key (`authlibKeyDir`). The public RSA key is exposed in the
bridge metadata as `signaturePublickey`.

If GML media is unavailable, `fallbackSkinUrl`/`fallbackCapeUrl` are used when configured; otherwise no
textures property is returned and vanilla shows the default/offline skin. `skinSource=mojang` and `none`
leave upstream textures untouched. `preferGmlSkins=true` replaces upstream textures.

`skinDomains` is merged with the backend host, fallback URLs, `127.0.0.1` and `localhost`.

---

## Download pipeline and safety

Downloads are written **only** under `downloadRoot` (default `%APPDATA%/GmlBridge/downloads` on Windows).
The service refuses a target inside the game directory, `.minecraft`, or outside `downloadRoot`.
Every relative path passes `PathSafety`:

- no absolute/drive/UNC paths, `..`, `.` or empty segments, NUL, ADS colons, reserved Windows names;
- symlink/junction ancestors must resolve inside the root;
- path length and duplicate checks;
- ZIP names are normalized to `/` and revalidated; ZIP-slip inputs are rejected.

Downloads use `java.net.http.HttpClient` streaming (never load whole files into memory), `.part` files,
`Range`/`If-Range` resume, BLAKE3 verification, bounded concurrency (1â€“32), free-space reserve check,
max-file-size guard, and per-file retry/backoff. The ZIP is written to `<profile>-<revision>-<platform>.zip.part`
and atomically moved. The ZIP is outside staging; optional staging cleanup never deletes the ZIP.

The ZIP optionally contains `manifest.json`, `download-report.json`, `README.txt`. A report is also written
next to the ZIP as `<zip>.report.json`.

Optional components are tracked in `.gml/profiles/<slug>/optional-selection.v2.json`. Toggling renames
only `mods/*.jar` to `.jar.disabled` (and back), validates dependencies/conflicts, and never hot-loads a mod.
A Minecraft restart is always required.

The pack screen can install missing mods into `<game>/mods` after explicit confirmation. That path is
separate from pack downloads, restricted to `mods/*.jar`, hash-verified, and reports that a restart is needed.

---

## Configuration

`gmlbridge-client.toml` is generated by NeoForge. Every key is editable from `GML: Settings`, grouped into:

- **Backend** â€” base URL/prefixes, launcher revision/channel/version, user agent, custom headers/query,
  timeouts, retry/backoff, proxy, TLS, request log.
- **Auth** â€” auth mode, all endpoint paths, machine kind/protocol/key algorithm, device/HWID, refresh
  threshold, auto-login/refresh, token storage/path, browser PKCE fields, TOTP field, auto game session.
- **Authlib** â€” enable/bridge, bind host/port, public base URL, upstream URL, mode, injector path, Mixin
  redirect, GML headers, session channel args, session mode, heartbeat/self-check/attach posture.
- **Skins** â€” source/base, cache dir/TTL, fallback, capes, texture templates, skin domains.
- **Downloads** â€” root, mode, platform, optional dependencies, globs, concurrency, hashes, resume, ZIP
  compression/metadata, staging cleanup, free-space reserve, cache, ZIP name template.
- **UI** â€” language, title buttons, pack tab, compact mode, confirmations, debug screen, icon cache.
- **Advanced** â€” manifest signature key/requirement, response-body logging, Java agent reporting, last server.
- **Security** â€” redaction, config export secrets, import confirmation.

`tokenStorage`:

- `memory` â€” tokens only for the current process;
- `file` â€” `tokenFilePath` with owner-only permissions (POSIX chmod / Windows ACL);
- `keychain` â€” Windows DPAPI via PowerShell `ProtectedData` with `CurrentUser` scope; falls back to a
  restricted file on non-Windows or if DPAPI is unavailable.

Secrets are never written to logs, filenames or the clipboard. The debug screen masks `Authorization`,
`X-HWID`, proof signatures, refresh credentials, access/refresh tokens, passwords, TOTP and seeds.
Config export excludes `trustStorePassword`, `customHwid` and other secret-typed entries unless
`exportConfigSecrets=true` is explicitly set.

TLS is verified by default. `tlsMode=insecure` disables verification and shows a red warning; it is for a
local development backend only. Custom trust stores are supported.

---

## Screens

- **GmlLoginScreen** â€” base URL, login/password/TOTP, access-token mode, custom HWID, remember device,
  sign in/saved session/refresh/logout/advanced/cancel, token expiry, API error + retry-after display.
- **GmlPackScreen** â€” Installed / Manifest / Compare tabs, search, status/policy/sort filters, icons,
  mod catalog names/descriptions/links, missing/mismatch/extra/optional statuses, optional toggles,
  install-missing confirmation, download selected/pack.
- **GmlDownloadScreen** â€” target folder, all modes/platform, optional/dependency/strip/verify/resume/ZIP
  options, concurrency/max size/compression, include/exclude globs, progress/speed/ETA/current file/errors,
  Start/Cancel, atomic ZIP and staging cleanup.
- **GmlSettingsScreen** â€” every config key by category, reset/export/import/test connection, Apply,
  restart-required and insecure-TLS warnings.
- **GmlDebugScreen** â€” latest redacted HTTP requests, Copy as cURL, Retry, Clear.
- **GmlServerScreen** â€” profile selection, manifest id, create game session, quick connect, copy address.

---

## Tests

`./gradlew test` covers:

- endpoint URL building, path encoding, headers and custom query;
- canonical proof string, Ed25519 sign/verify, base64url;
- BLAKE3/SHA-256 vectors and streaming hashing;
- locked-content digest determinism;
- path traversal / ZIP-slip / reserved names;
- ZIP atomic packaging and store/deflate;
- redaction (headers, JSON, query, cURL);
- 429 `Retry-After` and backoff;
- manifest/local comparison (OK, missing, hash mismatch, extra, optional-disabled, platform-other);
- mock HTTP login â†’ catalog â†’ manifest â†’ file download â†’ ZIP;
- download cancellation.

---

## Known limitations / intentional choices

- `browser_pkce` is listed in the config but is not enabled in this build because the GML v2 contract in
  this project does not define PKCE start/token endpoints. The UI explains that password or access-token
  sign-in should be used. `browserLoginRedirectUri`, start/token paths and client id are already configurable
  for deployments that add PKCE.
- Manifest envelope signatures are displayed/stored but full verification is disabled unless a public key
  is configured; the contract does not specify the exact signed canonicalization or key distribution.
  TLS remains the transport trust anchor.
- `MinecraftSessionServiceMixin` uses `UserApiService.OFFLINE`; Mojang chat-report/telemetry user attributes
  are intentionally not proxied. Multiplayer remains enabled.
- The mod is client-only; a server no-op is not implemented (no server entry points are registered).
- No mod hot-loading; all file changes require a restart.
- No anti-cheat/ban/authorization bypass is implemented or supported.

---

## Acceptance checklist

- [x] `./gradlew build` green.
- [x] `./gradlew test` green (45 tests).
- [x] `./gradlew runClient` launches the client (see run log).
- [x] GML title-screen buttons and all required screens exist.
- [x] Login, saved session, refresh, logout, TOTP field, HWID toggle/custom value, token expiry.
- [x] All API paths overrideable; retry/backoff and 401 refresh.
- [x] Catalog + manifest parsing and disk/memory cache.
- [x] Compare tab with OK/missing/hash mismatch/extra/optional-disabled/platform-other.
- [x] Optional selection v2 and safe `.disabled` toggling with dependency checks.
- [x] External download target, concurrency, resume, BLAKE3, free-space check, atomic ZIP.
- [x] ZIP-slip/path traversal tests and staging cleanup without deleting the ZIP.
- [x] Authlib bridge metadata/Yggdrasil proxy/local mode; early Mixin bootstrap with config plugin.
- [x] Skin/cape resolution with cache and signed textures property.
- [x] Game session + posture + heartbeat + ExitCleanup on shutdown.
- [x] Config screen for every key, JSON export/import, connection test.
- [x] Debug screen with redaction and Copy as cURL/Retry/Clear.
- [x] en_us/ru_ru localization.
- [x] README endpoint/config/limitations documentation.

---

## Legal / operational note

GML Bridge is a client compatibility tool for servers where the owner has explicitly approved an
alternative client. Do not use it to access servers, accounts or authorization you do not own or have
permission to use. The authors are not responsible for server policy violations caused by misuse.



