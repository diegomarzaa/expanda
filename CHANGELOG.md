# Changelog

Expanda follows [Semantic Versioning](https://semver.org/).

## [Unreleased]

## [0.4.0] - Unreleased

Major architecture, extensibility, testing, and UX release on branch `v0.4.0`.

### Added
- **Obsidian-Style Modular Plugin Hub (`Plugins` tab):**
  - Built-in modular capabilities toggleable individually: *Command Palette* (`;;`), *Quick Capture to Markdown* (SAF Obsidian/Logseq vault links), *Automation Bridge* (Tasker/Termux/local Intents), *Usage Statistics* (now opt-in), and experimental *Image Snippets* + zero-QWERTY *Helper IME Bridge* (`#8`).
  - Zero-code **Declarative `.zip` Packs** (`DeclarativePluginLoader`) blocking executable artifacts (`.dex`/`.jar`/`.apk`/`.so`) and Zip Slip path traversal.
  - Open **External Companion Plugin IPC v1** (`dev.diego.expanda.action.PLUGIN_PROVIDER`) with explicit capability consent, SHA-256 signing certificate pinning, `2 s` call timeouts, a 3-strike fault circuit breaker, and global **Safe Mode**.
  - **Installable Recipe Gallery** & offline community catalog (`docs/plugins-registry.json`, `examples/`).
- **Refined 5-Tab UI & Localizations:** Reorganized bottom navigation to **Snippets**, **Clipboard**, **Actions**, **Plugins**, and **Settings**; full translations in **English, Spanish, French, German, and Brazilian Portuguese**.
- **Diagnostic Playground & Streamlined Onboarding:** Redesigned `TestScreen` with field-type toggles (`Text`, `URL`, `Date`, `Email`, `Password`) and live step-by-step trace diagnostics without storing password input; streamlined 4-step onboarding reaching the first live expansion.
- **Engine, Dates, Math & Actions:** Shared `DateFormatMapper` with POSIX locales and relative offsets (`#3`), `{{counter}}`/`{{uuid}}`/`{{contact}}`/`{{plugin}}` template variables & transform pipes, `BigDecimal` math evaluator, inline snippet search trigger (`#15`), per-app **Only in / Except** allowlist/blocklist (`includedPackages` / `excludedPackages`), smart case (`sentenceCase` `#11`), and URL decode (`,ud` `#12`) plus opt-in utility actions (`,ue`, `,b64e`, `,b64d`, `,sl`, `,ul`, `,rl`, `,jp`, `,sgf`, `,wc`).
- **Import Conflict Preview & Undo:** New vs conflicting trigger count/diff summary, overwrite/skip/keep-both strategies, lossless `x_expanda:` metadata round-trips + *Strict Espanso export* option, persistent workspace **Undo last import**, crash-safe interrupted snapshot recovery, and SAF permission loss recovery.
- **Verification Infrastructure:** FOSS & Google Play distribution flavors, independent `:test-host` cross-app UI Automator module (Views, Compose, WebView `contenteditable`, passwords, URLs, cursors, undo), JVM scaling benchmarks (`100` / `1,000` / `10,000` snippets), split fast/emulator GitHub Actions CI, and `AGENTS.md`.

### Changed
- Replaced `O(N)` trigger scanning with an **`O(L_max)` Reversed Suffix Trie** + 128-LRU bounded regex cache in `MatchIndex` and `ExpansionCoordinator`.
- Moved usage statistics out of main bottom navigation into the opt-in `core.usage_stats` plugin module (`enabled` off by default for new simplicity focus).
- Split `SnippetEditorScreen` into a dedicated modular component adding snippet comments, 3-way Case & App Scope controls, and conditional plugin hooks.

### Fixed
- **#18:** Persistent Espanso YAML source files (`_imports.yml`, `x_expanda:`) across imports (Backup JSON, CSV, Texpand, Typing Hero, Espanso Hub), edits, cold-start DB projection rebuilds, and v5 (`0.3.2`) -> v6 schema upgrades (preserving `{foo}` literals).
- **#17 / Password bitmask collision:** Separated `InputType` class checks so `TYPE_TEXT_VARIATION_URI` (`0x10`) and date/email variations are no longer misclassified as `TYPE_NUMBER_VARIATION_PASSWORD` (`0x10`).
- **#6:** Lazy clipboard reads (`requiresClipboard`) and `EXTRA_IS_SENSITIVE` clipboard filtering to prevent premature OS clipboard access and IME dismissal.
- **#8:** Added Android 14+ (API 34+) Accessibility IME support (`onCreateInputMethod()`) alongside the optional Helper IME image bridge.
- **#16:** Case-insensitive prefix lookup in `SuggestionApplyLocator`.
- Fixed multi-marker `$|$` cursor selection math in `ClipboardPasteSupport`, doubled `''` scalar escaping in `EspansoSourceText`, and `syncWorkspaceMatches` match priority.

### Contributors & Attribution
Special thanks to everyone who filed issues, contributed PRs, or inspired improvements in v0.4.0:
`@sdjc84`, `@Crunchbits`, `@Narendraparidwal`, `@barccelo` ([`barccelo/expanda`](https://github.com/barccelo/expanda), GPLv3 — single-letter smart-case, test harness patterns, and local-PNG image snippet storage pattern), `@andersoal`, `@tamim282`, `@k3b`, `@hlecuanda`, `@taufanpr`, `@ahips`, and `@MitchSchwartz`.

## [0.3.2] - 2026-09-09
### Fixed
- **Keyboard closing while typing** on Samsung One UI 8.5 / Android 16: the accessibility service no longer reads the system clipboard on every keystroke, which was triggering an OS clipboard-access event that dismissed the IME (#6, needs on-device confirmation).
- **"Add example snippets" wiping user snippets**: the button now toggles to "Remove example snippets" when the bundled examples are installed and only removes those, never touching user-authored files (#7).

## [0.3.1] - 2026-08-29

Compatibility and reliability release. Expansion now works in more WebView-based
editors, and both the caret position and the suggestion popup match what you typed
in editors that throttle accessibility events.

### Fixed

- **Stale suggestion highlight** in WebView-based editors (Gmail compose, Chrome, Obsidian): we now read the text from the accessibility event itself instead of the framework cache.
- **Caret jumping to position 0** after expansion in Gmail-style composers: the service now clears the accessibility cache, refreshes the node, and reapplies the selection on the next frame if it drifted from what we requested.
- **Text corruption in WebView editors** (Discord, Chrome, most Capacitor apps): expansions in non-native editors now go through `ACTION_PASTE` first (which Blink treats as a real paste event), keeping `ACTION_SET_TEXT` as a fallback. Native `EditText` widgets still take the fast path.
- **Suggestion tap sometimes doing nothing**: tapping a snippet or action in the suggestion popup used to silently return when the accessibility cache reported outdated text. Now we refresh the node before reading, and if the typed prefix no longer matches the trigger we fall back to inserting the trigger at the caret instead of dropping the tap.

### Known limitations

- **Obsidian** still expands with the caret in the wrong position. Its Capacitor bridge desyncs with both `ACTION_SET_TEXT` and `ACTION_PASTE`, so a proper fix will need the `FLAG_INPUT_METHOD_EDITOR` API (Android 13+).
- **Google Docs** and other canvas-based editors do not expose text through accessibility at all; expansions don't fire there.
- **Chrome address bar** never emits text-changed events; a follow-up may add `TYPE_WINDOW_CONTENT_CHANGED` support.

## [0.3.0] - 2026-08-29

Major release. Rebuilt around Espanso-compatible matches and local-first storage, improved UI and a full onboarding/tutorial flow.

### Added

- **Espanso-compatible YAML library** — text/regex triggers (word boundaries, `propagate_case`, `case_sensitive`), portable variables.
- **Source** tab for full text based editing, possibility to save all data to a local folder.
- **Interactive tutorial** and workspace onboarding (accessibility, suggestions, source editing).
- **Playground** tab for testing snippets and the suggestion overlay without leaving the app.
- **Expansion undo** — press **Backspace** right after expanding to restore the original trigger.
- **Match disambiguation** when multiple snippets share the same trigger.
- **Full app backup/restore** (snippets, variables, settings, exclusions, actions).
- **Suggestion popup** is now resizable and closable with additional optional buttons.
- **Privacy controls**: clear clipboard history, reset stats, diagnostics copy, reset local data.
- **Example snippets pack** installable from the snippet list.
- **Sideload guidance for Android 13+ restricted settings** when installing outside Google Play.
- **LegacyTemplateMigrator** converts 0.2 inline tokens (`{FORM:}`, `{DATE:}`, `{CLIPBOARD}`, `{SNIPPET:}`, `{CURSOR}`, etc.) to Espanso variables on upgrade.

### Changed

- Rebuilt **Edit snippet** UI: visual token/variable toolbar, per-type Espanso variable editors, regex triggers with capture groups, and advanced matching options (word boundaries, case rules, multiple replacements).
- App bar shows the **Expanda icon and title** with the current section name (tap to open **About**).
- Better **per-app exclusion picker** (global and per-snippet).
- **Suggestion popup** now defaults near the top of the screen (away from the keyboard).
- Improved **Form variable editor**: inline Espanso defaults (`[[name=value]]`), native date/time default pickers, and choice default selection synced into the layout.
- License changed to **GNU GPLv3** (0.2.0 stays MIT).
- Text scale is now a 75–150% slider.
- Secondary snippet actions grouped in a compact toolbar with **search** (opens the keyboard immediately) and **sort** controls.
- Suggestion popup width/height sliders; optional diagonal resize handle.
- **Suggestion overlay enabled by default** for new installs.
- Unit tests and docs aligned with Espanso-only template syntax (removed legacy `{CURSOR}`, `{FORM:}`, etc.).
- Form overlay and picker UI: compact layout, proper action button sizing, list-style choice rows.

### Fixed

- **Clipboard variable** returning stale clipboard content in other apps.
- `propagate_case` default capitalization (first letter, per Espanso — not ALL CAPS).
- `case_sensitive` triggers now work on Android (no longer marked desktop-only).
- Case-matching UI: toggling one option auto-adjusts the other; no confusing save errors.
- `{{form}}` variables now render their full layout (with `[[field]]` placeholders) instead of staying unresolved.
- Random variables with `choices` stored as a quoted/bracketed string no longer expand literally as one option.

## [0.3.0-beta] - 2026-08-28

Pre-release tag for early testers. Functionally superseded by [0.3.0]; kept for users who installed the beta APK.

## [0.2.0](https://github.com/diegomarzaa/expanda/releases/tag/v0.2.0) - 2026-08-20

First stable public release.

### Added

- Cross-app text expansion through Android's Accessibility service.
- Movable suggestion popup for matching snippets and enabled actions.
- Multiple templates with first, random, sequential and manual selection.
- Dynamic cursor, clipboard, date, time, form, nested-snippet, line-break and send tokens.
- Tag organization, search, filtering and bulk snippet operations.
- Text, number, selection, deletion, cursor, clipboard, Android and Expanda actions.
- Optional local clipboard history and usage statistics.
- JSON backup plus CSV import and export.
- Material color schemes, custom color picker, text sizing, dark mode and AMOLED mode.
- Per-app exclusions, configurable triggers, matching controls and compatibility fallback.
- Accessibility disclosure, password-field filtering and popup lifecycle handling.
- Unit coverage for expansion, templates, actions, math, backups, CSV, suggestions and popup anchoring.

### Changed

- Replaced single-folder organization with multiple tags.
- Anchored the suggestion popup by its bottom edge so result changes expand upward.
- Moved the popup drag handle to the bottom and changed it to a horizontal grip.
- Added token highlighting in the editor and suggestion popup.

## [0.1.0] - Initial alpha

- Established the first text-expansion prototype.
- Added basic snippet storage, shortcut detection and accessibility-based replacement.
- Used as an early testing build while the complete workflow was developed.
