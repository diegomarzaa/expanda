# AGENTS.md — Expanda Engineering & Product Guide

Welcome, contributor or coding agent. Read this document before proposing architectural changes, core features, or pull requests in `diegomarzaa/expanda`.

## 1. Product Pillars

Expanda is built around three strict product pillars:

1. **Zero-App-Switch Mobile Productivity:** Typing a trigger, opening the floating Search / Command Palette (`;;` by default), capturing quick Markdown notes, or running offline text actions should work *inside* whatever app the user is already using — without bouncing back to Expanda.
2. **Offline-First & Least-Privilege Privacy:** Core `:app` **must never** declare `android.permission.INTERNET`, `android.permission.ACCESS_NETWORK_STATE`, or `android.permission.QUERY_ALL_PACKAGES`. No telemetry, no analytics SDKs, no remote code loading (`DexClassLoader` / dynamic `.apk`/`.jar`/`.so` execution), and no reading/storing password fields (`ExpansionCoordinator.isPasswordField`).
3. **Obsidian-Style Simplicity with Safe Extensibility:** Keep the default experience clean and distraction-free. Advanced workflows, experimental features (e.g., Image Snippets, Helper IME), and third-party/network/AI capabilities belong behind explicit plugin boundaries — **no AI models or network LLM clients in core**.

## 2. Decision Rubric: Core vs. Plugin

Place a capability in **Core** only when it directly serves reliable text expansion, Espanso YAML source fidelity, local clipboard safety, or zero-permission offline text transforms:
- Match engine (`MatchIndex`, `ExpansionEngine`), template rendering (`TemplateRenderer`), date/math formatting, offline text actions (`ActionEngine`), Accessibility/IME delivery (`ExpansionCoordinator`, `ExpansionAccessibilityService`).

Place a capability in a **Built-in Official Plugin Module (`BuiltInPlugins`)**, **Declarative Pack (`.zip`)**, or **External Companion APK Plugin (`PluginProtocol` IPC v1)** when:
- It is experimental or adds extra permissions/surfaces (e.g. `experimental.image_snippets`, `experimental.helper_ime`, `core.usage_stats`).
- It integrates external automation/storage ecosystems (`core.quick_capture`, `core.automation_bridge` for Obsidian/Logseq/Tasker/Termux).
- It requires `INTERNET`, third-party SDKs, OAuth, or future AI/LLM calls — those **must** live in an external user-installed companion APK speaking the versioned IPC protocol (`dev.diego.expanda.action.PLUGIN_PROVIDER`), subject to explicit capability consent and SHA-256 certificate pinning.

## 3. Architecture & Data Invariants

- **Source-First Espanso Persistence (`#18` Invariant):** `EspansoSourceRepository` is the single source of truth for snippet content. Linked SAF folders are authoritative; `filesDir/espanso-match/` holds the last-known-good snapshot; Room (`ExpandaDatabase`) is a rebuildable projection plus Android runtime metadata (usage counts, sequential counters, runtime settings).
  - Every imported, duplicated, tag-edited, or created snippet **must** persist to YAML source files and survive cold-start projection rebuilds and backup export/re-import.
  - Android-only fields (`comment`, `search_terms`, `included_apps`, `x_expanda:*` extensions) serialize cleanly under `x_expanda:` unless `strictEspansoExport = true` strips them cleanly for desktop Espanso.
  - Interrupted snapshot writes use crash-safe recovery (`recoverInterruptedSnapshotIfNeeded`); import operations record persistent undo snapshots (`undoLastImport`) and honor `ImportConflictStrategy` (`OVERWRITE_EXISTING`, `SKIP_EXISTING`, `KEEP_BOTH`).
- **Engine Performance (`engine/`):**
  - `MatchIndex` builds an `O(L_max)` Reversed Suffix Trie across text triggers, bounds regex triggers in a 128-entry LRU cache on a 128-character tail window, and evaluates `appliesToPackage(packageName)` (`includedPackages` vs `excludedPackages`).
  - Keep `diagnose()` in `MatchIndex` and `ExpansionCoordinator` accurate so Diagnostic `TestScreen` explains every match or rejection without logging sensitive input.
- **Typing Pipeline & Security (`service/`):**
  - `ExpansionCoordinator.isPasswordField()` inspects both `node.isPassword` and `inputType` class (`TYPE_CLASS_TEXT`, `TYPE_CLASS_NUMBER`) before checking variation masks — never confuse `TYPE_TEXT_VARIATION_URI` (`0x10`) with `TYPE_NUMBER_VARIATION_PASSWORD` (`0x10`).
  - Respect lazy clipboard reads (`#6`: only query system `ClipboardManager` when a matching candidate's variables/actions actually need clipboard text).
  - On API 34+, `ExpansionAccessibilityService` uses `FLAG_INPUT_METHOD_EDITOR` / `onCreateInputMethod()` (`xml-v34`); earlier APIs route via `ACTION_SET_TEXT` or WebView-safe `ACTION_PASTE` (with clipboard backup/restore when enabled).
- **Distribution Flavors (`foss` vs `play`):**
  - Never add `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` to `src/main` or `src/play`; it belongs exclusively in `src/foss`.
  - Gate sideloaded Restricted Settings copy with `BuildConfig.SHOW_SIDELOAD_GUIDANCE` and direct battery prompts with `BuildConfig.ALLOW_DIRECT_BATTERY_EXEMPTION`.

## 4. Testing Philosophy & Verification Commands

- **Write Behavior/Contract Tests, Never Overfitted Mocks:** Assert real invariants (e.g. 100-snippet `#18` lifecycle across restarts/rebuilds, `0.3.2` v5 -> v6 upgrades with `{foo}` literals untouched, UTF-16 emojis, password/URL bitmask separation, circuit breaker timeout isolation, `O(L_max)` lookup scaling across `100` / `1k` / `10k` snippets).
- **Fast Verification (run after changes):**
  ```bash
  ./gradlew --console=plain \
    :app:testFossDebugUnitTest :app:testPlayDebugUnitTest \
    :app:lintFossDebug :app:lintPlayDebug \
    :app:assembleFossDebug :app:assemblePlayDebug \
    :test-host:assembleDebug :test-host:assembleDebugAndroidTest
  ```
- **Benchmarks (`EngineBenchmarkTest`):**
  ```bash
  ./gradlew --console=plain :app:testFossDebugUnitTest --tests "dev.diego.expanda.engine.EngineBenchmarkTest"
  ```
- **Cross-App E2E UI Automator (`:test-host` on a dedicated English emulator with Expanda accessibility enabled):**
  ```bash
  adb install -r app/build/outputs/apk/foss/debug/Expanda-v*-foss-debug.apk
  ./gradlew --console=plain :test-host:connectedDebugAndroidTest
  ```
- Always verify merged manifests after dependency/manifest changes: zero `INTERNET`, `ACCESS_NETWORK_STATE`, `QUERY_ALL_PACKAGES` in both flavors; zero `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` in `play`.

## 5. Conventions & Release Hygiene

- Keep commits small, focused, and strictly free of secrets/keystores (`signing.properties` stays gitignored).
- Credit contributors and upstream references (such as `barccelo/expanda` GPLv3) in `CHANGELOG.md`.
- Maintain Android UI translations across all 5 supported locales (`values`, `values-es`, `values-fr`, `values-de`, `values-pt-rBR`) with balanced XML key sets.
- Keep `fastlane/metadata/android/` strings within store hard limits (`short_description.txt` <= 80 chars, `changelogs/*.txt` <= 500 chars, `full_description.txt` <= 4000 chars).
