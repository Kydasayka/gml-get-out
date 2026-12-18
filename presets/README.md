# Presets

This folder is the **single source of truth** for built-in presets. Gradle copies every file here into the mod jar
under `assets/gmlgetout/presets/`, and the same folder can be uploaded to GitHub for auto-update.

## Files

| File | Purpose |
|---|---|
| `index.json` | List of preset files that ship inside the jar. Relative entries are resolved against the index URL. |
| `default.json` | The default preset every user sees. Replace it with your server preset. |
| `vestalis-2026-12-18.json` | Ready Vestalis preset (signin, checkToken session, X-Client-Signature v3, authlib via access token, Vestalis profile catalog/manifest via `/api/v1/profiles` and `/api/v1/profiles/info`, filtered profile files, SHA-1 downloads). |
| `example-x-client-signature.json` | Template for custom login packets and HMAC request signing. |
| `sources.json` | Copied to `config/gmlgetout/presets/sources.json` on first launch. Put your GitHub raw index URL here. |

## Ship your own default

1. Copy `default.json` to a new file, for example `my-server.json`.
2. Fill in `backend.baseUrl`, auth paths, authlib settings and, if needed, a `packets` object.
3. Add the file name to `index.json`.
4. Delete or replace `default.json` if you do not want the clean preset to ship.
5. Run `./gradlew build`. The preset is embedded automatically.

The exported preset from the game (`Presets -> Export`) already has the right shape; edit its metadata and copy it here.

## GitHub auto-update

1. Push this folder to your repository (`Kydasayka/gml-get-out` by default in `sources.json`).
2. On a fork, edit `sources.json` and replace `Kydasayka/gml-get-out` with your `OWNER/REPO`; `enabled` is already `true`.
3. Keep `autoUpdate` set to `true` and choose an `intervalMinutes` value.
4. Build and distribute the mod. Users receive the source automatically on first launch.
   Existing installations keep their old `config/gmlgetout/presets/sources.json`; delete it to let the new bundled
   file be copied on the next launch.
5. When you change a preset, bump its `version` so the game shows an **UPDATE** badge. If
   `presets.autoApplyUpdates` is enabled in the config, the active preset is re-applied automatically.

You can also add any raw `index.json` or `preset.json` URL from the **Presets -> Add** button without rebuilding the
mod. GitHub `blob` links are converted to `raw.githubusercontent.com` automatically.

The `sourceUrl` field inside a preset is metadata for publication and update checks. Auto-update itself is driven by
`sources.json` (or a source added from the Presets screen); a local preset that is not listed in any source is not
downloaded automatically.

## Security

Presets may contain a signature salt and other server-side secrets. Anyone with the preset JSON can read them. Only
publish presets you are allowed to share. The game never writes the salt to logs or the debug screen.
