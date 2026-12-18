# Expanda v0.4.0 Execution Progress

Tracks completed, verified, and pending work on branch `v0.4.0` so long runs can resume safely without losing context.

## Phase 1: Distribution, Manifest & Gradle Baseline
- **Implemented (`ae4065c`):** Split `foss` and `play` distribution flavors, added Gradle wrapper SHA-256 verification, Robolectric/TestCore test setup, `flagInputMethodEditor` (`xml-v34`), zero `INTERNET` / `QUERY_ALL_PACKAGES` manifest guarantees, and `ExpandaHelperImeService` stub.
- **Verified (`ae4065c`):** `./gradlew :app:assembleFossDebug :app:assemblePlayDebug` succeeded; merged manifests verified zero `INTERNET` in `fossDebug`/`playDebug` and zero `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` in `playDebug`.

## Phase 2: Data Model, Persistence, Sync, `#18` & External Importers
- **Implemented (`73de195` + follow-up):** Decoupled `normalizedCase()`, fixed `ExpandaDatabase` v6 columns/counter state/cleanup, fixed `#18` CSV/JSON backup & external format source persistence, single-run `{foo}`-safe legacy migration, workspace SHA-256 fingerprint caching, lossless `x_expanda:` round-trips + strict Espanso export, `stripQuotedScalars` doubled-quote loop fix, `syncWorkspaceMatches` match priority, `ImportConflictStrategy` / `analyzeImportConflicts` / `undoLastImport`, interrupted snapshot recovery, and SAF `SecurityException` recovery.
- **Verified:** Baseline unit test suite (`151` tests) passed at `73de195`. Final verification batch pending after all v0.4.0 modules land.

## Phase 3: Core Engine, Math, Dates, Actions & Benchmarks
- **Implemented:** Reversed Suffix Trie + 128-LRU regex `MatchIndex` (`O(L_max)` lookup + `diagnose()`), shared `DateFormatMapper`, `TemplateRenderer` pipes/`counter`/`uuid`/`contact`/`plugin`/mutual-cycle detection/parent `$|$` preservation/64 KB cap/Unicode `stableFieldName`/`optionValues`, `MathEvaluator` (`BigDecimal DECIMAL128`, depth 64), `ActionEngine` (`sentenceCase`, apostrophe `titleCase`, `,ud` + offline actions, mid-text math, `OpenClipboardPicker`), `TemplateTokenEditor` surrogate-pair safety, `ClipboardPasteSupport` multi-marker fix, and comprehensive contract + benchmark (`100`/`1k`/`10k`) tests.
- **Pending:** Final batched Gradle run to record exact benchmark latency/memory numbers below.

## Phase 4: Plugin System, Safe Mode, Recipes & Examples
- **Implemented:** Created Obsidian-style plugin hub (`PluginModels`, `PluginProtocol` v1 IPC with 2s timeout & 3-strike circuit breaker, `BuiltInPlugins` [Command Palette/Quick Capture/Automation Bridge ON; Usage Stats/Image Snippets/Helper IME OFF], `PluginStateStore` with Safe Mode & SHA-256 cert pinning, `DeclarativePluginLoader` blocking `.dex`/`.apk`/traversal, `ExternalPluginClient`, `QuickCaptureExecutor`, `AutomationBridgeExecutor`, `ImageSnippetStore` w/ Base64 backup portability, `RecipeGallery`, `PluginRegistry`), wired into `ExpandaApplication`/`BackupCodec`/`MainViewModel`, added documented examples under `examples/sample-plugin-pack/` & `examples/sample-external-plugin/`, and added `PluginSystemContractTest.kt`.
- **Pending Verification:** Included in final batched FOSS + Play Gradle run.

## Phase 5: Accessibility Service, Coordinator, IME & Clipboard
- **Implemented:** Created `DeviceCapabilities.kt`, `ExpansionCoordinator.kt` (O(L_max) `MatchIndex` caching, class-aware URL/Date/Email-safe `isPasswordField`, `#6` lazy clipboard checking, `diagnose()`), completed `ExpandaHelperImeService.kt` (`commitContent` PNG + clipboard strip), hardened `ClipboardMonitor.kt` (`EXTRA_IS_SENSITIVE` + `markSelfWrite`), fixed `ClipboardCaptureActivity.kt`, `ExpansionTileService.kt`, `SideloadAccess.kt` (flavor gating), `#16` `SuggestionApplyLocator.kt`, upgraded `ExpansionAccessibilityService.kt` (API 34+ `onCreateInputMethod()` for `#8`, `#15` search/Command Palette/Clipboard/QuickCapture overlays, image/capture/automation hooks, choice Spinner default, `pasteFallbackEnabled`, `safeRecycle()`), polished `ProcessTextActivity.kt` read-only copy, and added `TypingPipelineContractTest.kt`.
- **Pending Verification:** Included in final batched FOSS + Play Gradle run.

## Phase 6: Modular 5-Tab UI, Diagnostic Playground, Onboarding & i18n
- **Implemented:** Updated `SnippetMatchingOptionsCard` (3-way Case & App Scope controls), extracted `SnippetEditorScreen` (comment, `includedPackages`, safe preservation of `counter`/`uuid`/`contact`/`plugin` vars, conditional Image/QuickCapture/Automation plugin hooks), created `ClipboardScreen` and `PluginsScreen`, upgraded `TestScreen` into Diagnostic Playground and `TutorialScreen` into 4-step live onboarding, refactored `ExpandaApp` to 5 localized tabs (`Snippets`, `Clipboard`, `Actions`, `Plugins`, `Settings`) with overlay `Source` & `Playground`, added Settings Capability Matrix / Search+Palette triggers / `strictEspansoExport` / `permissionLost` recovery / Undo import, enhanced `MainActivity` `ImportPreviewDialog` with conflict diffs & strategies + Snackbar Undo, and localized all 94 XML strings across `en`, `es`, `fr`, `de`, and `pt-rBR`.
- **Pending Verification:** Included in final batched FOSS + Play Gradle run.

## Phase 7: Independent `:test-host` UI Automator Module & Split CI Workflows
- **Implemented:** Added standalone `:test-host` app (`dev.diego.expanda.testhost`) with `TestHostActivity` (plain/multiline/password/URL/preselected+Unicode `EditText`, Compose `BasicTextField`, offline `WebView` `contenteditable` + `<form>`), `SecondaryHostActivity`, and `ExpandaUiAutomatorTest` exercising cross-app expansions, `$|$` cursor positioning, backspace undo, password immunity, clipboard substitution, choice overlay picking, focus switches, and AccessibilityService disable/re-enable recovery; split GitHub Actions into fast `.github/workflows/ci.yml` (FOSS + Play tests/lint/assemble + manifest/Fastlane invariants) and `.github/workflows/ci-emulator.yml` (API 28 + API 34 emulator E2E + benchmark runs).
- **Pending Verification:** Included in final batched FOSS + Play Gradle run (`:test-host:assembleDebug`, `:test-host:assembleDebugAndroidTest`). Connected emulator execution scheduled in CI / device testing (`docs/MANUAL_TASKS.md`).

## Phase 8 (Remaining)
- **Pending:**
  - `AGENTS.md`, `docs/PLUGINS.md`, `docs/plugins-registry.json`, `docs/DISTRIBUTION.md`, `docs/MANUAL_TASKS.md`, `CHANGELOG.md`, `PRIVACY.md`, `PERMISSIONS.md`, `README.md`, `fastlane` checks, and ONE final FOSS + Play verification pass
