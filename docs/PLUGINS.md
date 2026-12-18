# Expanda Plugin & Extensibility Guide

Expanda follows an Obsidian-inspired extensibility model: keep the core app fast, simple, and offline, while enabling modular built-in features, shareable zero-code packs, and companion Android plugins over a versioned IPC contract.

## 1. Three Plugin Tiers

### Tier 1 — Built-in Modular Capabilities (`BuiltInPlugins`)
Shipped offline inside Expanda and toggleable individually from **Plugins**:
- **Default ON:**
  - `core.command_palette` — Quick search & command launcher (`;;` by default) across snippets, Quick Capture targets, and active plugin commands.
  - `core.quick_capture` — Append timestamped Markdown notes directly to linked SAF vault folders (Obsidian/Logseq) or private app notes.
  - `core.automation_bridge` — Trigger configured Tasker tasks (`tasker:TaskName`), broadcasts (`broadcast:pkg/action`), activities (`activity:...`), or URIs (`uri:...`) when a snippet expands.
- **Default OFF / Experimental:**
  - `core.usage_stats` — Local expansion counts & saved character estimation (moved out of main tabs to keep core UI focused).
  - `experimental.image_snippets` — Attach local PNG images (<= 2 MB) to snippets for `FileProvider` clipboard copy or Helper IME insertion (`barccelo/expanda` pattern).
  - `experimental.helper_ime` — Optional zero-QWERTY utility keyboard (`ExpandaHelperImeService`) implementing `InputConnectionCompat.commitContent` for rich PNG paste on demand.

### Tier 2 — Declarative Packs (`.zip`)
Zero-code bundles loaded locally via Android's document picker (`DeclarativePluginLoader`). See [`examples/sample-plugin-pack/`](../examples/sample-plugin-pack/README.md).
- Structure: `expanda-plugin.json` manifest + YAML match/variable files.
- **Security Guarantee:** Zip Slip path traversal is blocked, and any archive containing executable artifacts (`.dex`, `.jar`, `.apk`, `.so`, `.odex`, `.oat`) is rejected immediately.

### Tier 3 — External Companion APK Plugins (`PluginProtocol` v1 IPC)
Separate user-installed Android apps discovered via Android package visibility intent query (`dev.diego.expanda.action.PLUGIN_PROVIDER`, protocol version `1`). See [`examples/sample-external-plugin/`](../examples/sample-external-plugin/README.md).
- **Discovery & Consent:** External providers start disabled until the user explicitly reviews their declared `PluginCapability` list (`PROVIDE_VARIABLES`, `PROVIDE_COMMANDS`, etc.) and approves consent.
- **Signing Certificate Pinning:** Expanda records the provider APK's SHA-256 signing certificate digest (`PluginStateStore`). If an installed package changes signature, consent is revoked immediately (`SIGNATURE_MISMATCH`).
- **Timeout & Fault Circuit Breaker:** Every IPC call uses a strict `2000 ms` timeout (`CALL_TIMEOUT_MS = 2_000L`). After `3` consecutive timeouts/errors (`MAX_CONSECUTIVE_FAILURES = 3`), the circuit opens (`FAULT_CIRCUIT_OPEN`) so a malfunctioning plugin cannot freeze typing.
- **Safe Mode:** Flipping **Safe Mode** on in the **Plugins** tab immediately suspends all experimental built-ins, declarative packs, and external APK providers while leaving core expansion uninterrupted.

## 2. Offline-First Community Directory (`plugins-registry.json`)

Because core Expanda never declares `android.permission.INTERNET`, it does not fetch plugin indexes in the background. Users browse [`docs/plugins-registry.json`](plugins-registry.json) or GitHub docs directly and install packs offline through Android's document picker (SAF) or Companion APKs through F-Droid / Obtainium / Google Play.

## 3. Future Integrations (AI, Network Lookup, Sync Adapters)

Core Expanda intentionally excludes AI inference and network clients. Any future LLM assistant, web lookup variable, or cloud sync integration should be shipped as an independent Companion APK implementing `PluginProtocol` v1 so users opt in explicitly, grant network permissions only to the companion app, and retain full offline guarantees in Expanda itself.
