# Expanda Plugin & Extensibility Guide

Expanda follows an Obsidian-inspired extensibility model: keep the core app fast, simple, and offline, while enabling modular built-in features, shareable zero-code packs, and companion Android plugins over a versioned IPC contract.

## 1. Plugin Kinds

### Built-in Modules (`BuiltInPlugins`)
Shipped offline inside Expanda and listed under **Included** in the Plugins tab. Each one has its own settings screen.
- **Always on:** `core.text_actions` — offline text transforms. It has no switch; each action is turned on or off on its own screen.
- **Default ON:**
  - `core.command_palette` — Quick search & command launcher (`,,` by default; the search trigger is set on the same screen).
  - `core.suggestions` — Floating suggestion list while typing. Its switch is the `suggestionEnabled` setting.
  - `core.quick_capture` (beta) — Quick notes: save text to Markdown files in folders you link (Obsidian, Logseq) or inside Expanda, with your own file names and formats.
  - `core.usage_stats` — Local expansion counts (snippet ID, app package and time). Its switch is the `statisticsEnabled` setting.
- **Default OFF:**
  - `core.clipboard_history` — Keeps copied text for re-pasting. Its switch is the `clipboardHistoryEnabled` setting; passwords and sensitive content are never stored.
  - `experimental.image_snippets` (beta) — Attach local PNG images (<= 2 MB) to snippets for `FileProvider` clipboard copy (`barccelo/expanda` pattern).

### Snippet packs are not plugins
Declarative `.zip` packs (`expanda-plugin.json` + YAML files, see [`examples/sample-plugin-pack/`](../examples/sample-plugin-pack/README.md)) only add snippets. They install from **Snippets → Import**, like any other file. Zip Slip paths and executable artifacts (`.dex`, `.jar`, `.apk`, `.so`, `.odex`, `.oat`) are rejected.

### External Companion APK Plugins (`PluginProtocol` v1 IPC)
Separate user-installed Android apps discovered via Android package visibility intent query (`dev.diego.expanda.action.PLUGIN_PROVIDER`, protocol version `1`). See [`examples/sample-external-plugin/`](../examples/sample-external-plugin/README.md).
- **Discovery & Consent:** External providers start disabled until the user explicitly reviews their declared `PluginCapability` list (`PROVIDE_VARIABLES`, `PROVIDE_COMMANDS`, etc.) and approves consent.
- **Signing Certificate Pinning:** Expanda records the provider APK's SHA-256 signing certificate digest (`PluginStateStore`). If an installed package changes signature, consent is revoked immediately (`SIGNATURE_MISMATCH`).
- **Timeout & Fault Circuit Breaker:** Every IPC call uses a strict `2000 ms` timeout (`CALL_TIMEOUT_MS = 2_000L`). After `3` consecutive timeouts/errors (`MAX_CONSECUTIVE_FAILURES = 3`), the circuit opens (`FAULT_CIRCUIT_OPEN`) so a malfunctioning plugin cannot freeze typing.
- **Safe Mode:** Turned on in **Settings > Advanced**. It pauses the extension modules (quick capture, images, statistics) and external APK providers. The palette, text actions, clipboard history and suggestions keep working. The Plugins list shows one banner while it is on.

## 2. Adding Plugins, Snippet Packs and the Catalog

The Plugins tab has one list and an **Add plugin** row. The row opens a sheet with three options: install a `.zip` pack, import a catalog, and a guide to create plugins. Nothing is downloaded: Core Expanda never declares `android.permission.INTERNET`.

- **Snippet packs** live in **Snippets → Packs**. Installing one checks its triggers against the library first (`SnippetPackPlanner`); existing triggers are skipped unless the user chooses otherwise.
- **Declarative `.zip` packs**: installed from a local file via the document picker.
- **Catalog**: a `.json` file the user imports. The app keeps the last valid file (`PluginCatalogStore`) and lists its entries in the sheet. Format: see [`plugins-registry.json`](plugins-registry.json). Parsing lives in `PluginCatalogCodec`.

`PluginCatalogEntry` already carries `minProtocolVersion`, so a future companion app or a hosted index can publish plugins that the app lists without an update: the app only needs to read the same file shape from a different source.

Expanda shows plugin names and descriptions from its own string resources (`strings_plugins_ui.xml`, prefix `plg_`). Plugins that come from packs or companion APKs show the name and description they declare, so write them in plain language.

## 3. Future Integrations (AI, Network Lookup, Sync Adapters)

Core Expanda intentionally excludes AI inference and network clients. Any future LLM assistant, web lookup variable, or cloud sync integration should be shipped as an independent Companion APK implementing `PluginProtocol` v1 so users opt in explicitly, grant network permissions only to the companion app, and retain full offline guarantees in Expanda itself.
