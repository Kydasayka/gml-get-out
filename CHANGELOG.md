# Changelog

## 1.1.0 — "Get Out!"

- Renamed the project to **GML: Get Out!** and replaced the icon/logo.
- Removed the pre-selected Inspirato backend. The first launch starts without a server.
- **Breaking migration:** the mod id, config file, bootstrap file and config directory changed from `gmlbridge` to
  `gmlgetout`. Remove the old `gmlbridge-1.0.0.jar` before installing this build; old config/token/preset paths are not
  migrated automatically.
- Added JSON presets:
  - built-in presets from the repository-level `presets/` folder;
  - local presets in `config/gmlgetout/presets/`;
  - remote presets from GitHub raw `index.json` / `preset.json`;
  - background update checks, manual refresh, update badges and optional auto-apply.
- Added the in-game **Presets** screen: apply, export current config, add source, open folder, packets editor.
- Added the in-game **Packets** editor for `config/gmlgetout/packets.json` with JSON validation and a signature test.
- Added packet customization:
  - full `login.bodyTemplate` and `login.mergeBody`;
  - response mapping for non-standard login JSON;
  - custom `session` request (method/body/responseMap) and access-token rotation on check;
  - templated headers and query parameters;
  - HMAC-SHA256/SHA1 and SHA256/SHA1/MD5 signatures with hex/base64/base64url;
  - `saltEncoding: hex` for raw HEX HMAC keys;
  - configurable `X-Client-Signature` (or any header), timestamp/nonce headers and path patterns;
  - per-path rules with optional signature override.
- Added the ready **Vestalis (18.12.2026)** preset from the Vestalis Launcher capture: signin, checkToken session,
  `X-Client-Signature` v3, authlib via access token and Vestalis skin domains.
- Added Vestalis profile catalog and manifest support (`backend.catalogMode=vestalis`):
  - `GET /api/v1/profiles` profile list and `POST /api/v1/profiles/info` file list, with the raw access token in
    `Authorization` for `/profiles/info`;
  - selectable Vestalis profiles (`Aeronautics`, `CreateYans6`, `TEST`) in the server screen and a profile
    switcher on the pack screen;
  - Vestalis file manifests in the pack compare/install screen and download modes;
  - automatic profile-file filtering: keeps `mods/`, `config/`, `defaultconfigs/`, `configureddefaults/`,
    `kubejs/`, `scripts/`, `resourcepacks/`, `shaderpacks/`, `datapacks/`, `data/`, `local/`, `tacz/`,
    `global_packs/`, `openloader/`, `patchouli_books/` and `servers.dat`; drops `shared data/` (`assets/objects`,
    runtime), `libraries/`, `client/`, logs, saves, caches and launcher metadata;
  - `/api/v1/file/{sourceId}` downloads verified with SHA-1;
  - configurable `backend.profileListPath`, `backend.profileInfoPath`, `backend.profileFilePath` and
    `backend.profileInfo*` request values;
  - redaction of `userAccessToken` in logs and Copy as cURL.
- Added SHA-1 support to `HashVerifier` for manifests that declare `sha-1`.
- Fixed **Install missing** reporting every non-mod manifest file as an error (for Vestalis this was 2757 errors
  after the profile filter): only missing `mods/*.jar` rows are sent to `GameInstaller`; configs, resource packs,
  shader packs and other files are left to **Download pack**.
- Fixed authlib public key loading for Vestalis metadata that uses `signaturePublicKey` (capital K) instead of
  `signaturePublickey`; the skin key is now available at startup and the repeated Yggdrasil key warnings stop.
- Added automatic Vestalis server-address detection from the profile's `servers.dat`: the selected profile
  server (for Aeronautics `keks.vestalis.xyz:25570`) is pre-filled in `GmlServerScreen` instead of keeping
  `localhost:25565`. The manifest cache key was bumped to `vestalis-manifest-v2-*.json` so old cached manifests
  without the server address are refreshed.
- Added `hwidMode=vestalis`: reuses `%LOCALAPPDATA%\Vestalis\Launcher\data\device.dat` (or a stable
  `config/gmlgetout/hwid-vestalis`) because Vestalis binds its token to the exact X-HWID.
- Added `authlib.requireGameSession` (default `true`) and optional authlib request signing for deployments where
  authlib uses the access token directly, like Vestalis.
- Authlib proxy now applies packet rules to upstream requests and can skip GML game-session creation.
- Added a "no server selected" hint on login, server and pack screens.
- Added preset update settings under Advanced.
- Reworked the settings screen toolbar and added direct Presets/Packets access.
- Added unit and mock-HTTP tests for packet signing, packet rules, presets and remote preset indexes.
- Added GitHub CI, `.gitattributes`, a proper `.gitignore`, LICENSE and this changelog.
- Main menu now has one compact `GML...` button that opens a dedicated GML menu, so the vanilla buttons and
  version/copyright text are never overlapped.
- Restored the original **GML Bridge** icon/logo (blue `GML BRIDGE` avatar) for the mod icon and mod-list logo.
- Added a complete first-use guide from scratch in `docs/GUIDE.md` (Prism/NeoForge setup, Vestalis preset, sign-in,
  profile selection, mod install, pack download, server address and troubleshooting).
- Release workflow and `docs/make-release.ps1` now bundle `GUIDE.md` alongside README, presets and release notes.
- Fixed Linux/macOS compatibility for the authlib key directory: `SecureFiles` now sets POSIX directories to `0700`
  (`rwx------`) instead of `0600`, so `TextureSigner` can create keys on Linux runners; `PathSafetyTest` is now
  platform-independent. GitHub Actions tests pass on Ubuntu.
- Prepared repository links for `https://github.com/Kydasayka/gml-get-out` and enabled the built-in preset auto-update
  source in `presets/sources.json`.
- License changed to **GNU GPL v3.0 only** (`GPL-3.0-only`); `LICENSE` now contains the canonical GPL-3.0 text so
  GitHub detects the repository license as GPL-3.0 instead of "Other", and the project notice moved to `NOTICE`.
- Full text added to `LICENSE`.
- Added real dev-client screenshots for the custom widgets and kept the community artwork in the README.

## 1.0.0

- Initial GML Bridge implementation: login/TOTP, authlib bridge, skins, manifest comparison, pack downloads.
