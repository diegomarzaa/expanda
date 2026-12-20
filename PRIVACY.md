# Privacy

Effective date: 19 December 2026

Expanda processes text strictly on your Android device. Core `:app` does not declare `INTERNET`, `ACCESS_NETWORK_STATE`, or `QUERY_ALL_PACKAGES`, and contains no advertising, analytics, or tracking SDKs.

## Data Expanda processes

The Accessibility service receives events from the active editable field so it can detect shortcuts, show suggestions or the Command Palette, and insert the expanded result. Shortcut matching runs in memory. The expansion log does not include the text you typed. The Diagnostic Playground displays match evaluation traces in-memory without recording sensitive text or password inputs.

Expanda ignores fields that Android identifies as password fields (`isPassword` or password `inputType` class/variation), while preserving non-password URL, email, and date inputs. You can also restrict snippets per app (*Only in* or *Except*) or exclude applications globally.

## Data stored on the device

Expanda stores the following data in its private app storage (and optionally in user-selected SAF folders for Espanso sync or Quick Capture Markdown notes):

- Snippets, templates, variables, tags, comments, search terms, and matching settings (`espanso-match/` YAML + local SQLite database).
- App settings, excluded/included app rules, and saved overlay window coordinates.
- Local PNG image snippets (when the experimental `experimental.image_snippets` module is enabled).
- Up to 200 recent non-pinned clipboard entries plus pinned items when clipboard history is enabled. Android clips flagged `EXTRA_IS_SENSITIVE` (passwords/OTPs) are skipped automatically.
- Usage statistics are on by default. Each expansion records the snippet ID, destination app package and timestamp locally, and increments a counter. Disable collection and reset statistics under **Plugins → Usage statistics**.

Expanda stores no account, advertising identifier, or remote analytics identifier.

## Clipboard access

With clipboard history enabled, Expanda reads available text on clipboard changes and when the app resumes. Disable history to stop automatic collection. Explicit clipboard actions and templates can still read text. Clips marked sensitive are excluded from history and invalidate cached text. You can clear or unpin items under **Plugins → Clipboard history**.

The optional paste fallback temporarily places the replacement on the system clipboard, marked sensitive. It skips paste if the previous clip is unavailable or marked sensitive. Restoration is best effort, and only attempted while the temporary clip is still identifiable. If Android blocks access or the process stops, the temporary text may remain on the clipboard.

## Plugins, Quick notes & External Providers

- **Built-in modules & declarative `.zip` packs:** Execute locally with no network permission and no dynamic executable code (`.dex`/`.jar`/`.apk`/`.so` blocked).
- **Quick notes (beta):** Writes Markdown notes exclusively to app-private notes or the SAF folders you choose. A short list of recent notes stays in private storage so you can view, undo or retry them. You can clear it from the plugin. “Save to notes” only receives text you select or share.
- **External companion APK plugins (IPC v1):** Require explicit review of requested capabilities (`PluginCapability`), pin the provider APK's SHA-256 signing digest, enforce 2s call timeouts + circuit breakers, and can be paused immediately via **Safe Mode**.

## Custom actions

Scripts receive the text in the scope you choose and run locally in an isolated JavaScript sandbox. Review imported scripts before enabling them. Shared action files may include your code and sample text.

## Network access and sharing

Expanda itself cannot open network sockets (`INTERNET` is not declared). System Share actions dispatch locally on the device only when invoked by you.

## Backups and exports

Automatic Android cloud backup (`allowBackup`) is disabled in the manifest. Full JSON backups, CSV exports, and Espanso YAML exports are created only when triggered by you through Android's document picker and may contain unencrypted snippet text and local PNGs (Base64 in JSON backups).

## Data deletion

Delete snippets inside the app, undo the previous import, clear clipboard history/statistics, or use **Settings → Reset Expanda** / Android **Clear storage** to wipe all local app data. Linked external SAF folders are never deleted when unlinked.

## Permissions & Contact

See [PERMISSIONS.md](PERMISSIONS.md) and [docs/DISTRIBUTION.md](docs/DISTRIBUTION.md). For privacy questions open a public [GitHub issue](https://github.com/diegomarzaa/expanda/issues) without private data, or follow [SECURITY.md](SECURITY.md).
