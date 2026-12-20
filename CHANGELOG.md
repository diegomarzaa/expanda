# Changelog

Expanda follows [Semantic Versioning](https://semver.org/).

## [Unreleased]

## [0.4.1] - 2026-12-20

First stable release of the 0.4 series. It includes everything in the [0.4.1 beta](#041-beta---2026-12-19), plus the changes below.

> **Quick notes is in beta.** It works, but screens and options may still change. Keep a backup of important notes and [tell me what fails](https://github.com/diegomarzaa/expanda/issues/new?template=bug-report.yml).

### Quick notes (beta)

- **Save a quick note with a snippet.** Type its shortcut and the text goes to your note. A short notice lets you undo it or view the file in your editor. Saving from the `,,` palette is optional and off by default.
- **Snippets that only save.** A snippet can now send its text to a note without writing it in the app. The Quick notes snippet pack works this way.
- **Save notes from anywhere.** Use “Save to notes” on selected text or in Share, add a New note button to quick settings, or give each destination its own shortcut.
- **Your notes, your way.** Create as many destinations as you want, each with its folder, file name, format and position in the file. Destinations are now part of full backups; folders have to be chosen again on another phone.
- **Quick notes have their own screen.** Create snippets that save notes, choose other ways to save, set up destinations and read what you saved. It is in Plugins and in the Snippets menu.
- Quick notes no longer risk replacing a file they could not read, and a note that fails to save is kept so you can try again.
- Quick notes keep tasks as tasks, no longer write the time twice, and go to the destination you pick in the command palette.

### Added

- **Know what works in Espanso.** Each snippet says whether it is the same in desktop Espanso, changes there or only works in Expanda, and why. Filter the list from the Snippets menu and see a summary before exporting.
- **Optional Backspace undo** in Settings → Expansion. Turn it off to keep Backspace deleting normally after an expansion. It stays on by default and is included in backups. Contributed by `@rorotheworld` ([#22](https://github.com/diegomarzaa/expanda/pull/22)).
- **Espanso files from the Snippets tab.** A button next to + opens your YAML files directly.

### Changed

- **Capitals are easier to choose.** Each option shows an example, new snippets accept any capitals by default, and you can change the rule for many snippets at once. The default is in Settings → Expansion. (#17)
- **A simpler Espanso files screen.** The open file is highlighted and marked while it has unsaved changes, and it stays open after saving or syncing. Save is always at the top, the linked folder takes one line, and the rest moved to a menu. Saving no longer asks twice, switching files offers to save or discard, and YAML errors show the line.
- **Change folder without losing track of your files.** Tap the folder on the Espanso files screen to pick another one, then copy your files there, use only what it contains or start from scratch. The previous folder is left as it was.

### Fixed

- Sending a message right after an expansion no longer brings the previous text back in the next message. Expanda mistook the emptied field for Backspace. (#21)
- “Export only standard Espanso” now also applies when exporting a single file, and keeps comments and desktop-only snippets.
- Tapping a suggestion always removes what you typed, whatever its capitals, also when suggestions search inside shortcuts. (#16)
- Copied capitals now follow Espanso: `;Ols` capitalizes the first letter and `;OLS` writes everything in capitals.
- Two snippets whose shortcuts only differ in capitals, such as `;a` and `;A`, no longer ask which one to use.
- Read saved Espanso folder settings directly when loading or editing the workspace, avoiding stale folder state and a timing failure in the persistence checks.
- Source editing errors remain visible while the keyboard is open, including YAML validation and save failures.
- The visual snippet editor keeps the reason on screen when a snippet cannot be saved, instead of a brief message that the keyboard could cover.
- Snippets and Settings distinguish an enabled Accessibility service from a disconnected one and offer the recovery settings. Diagnostics include connection status.
- Expanda no longer asks you to turn on Accessibility when it is already on. Android can store the service under a short name that Expanda did not recognize; this also affected the Quick Settings tile and the test screen.

## [0.4.1-beta] - 2026-12-19

### What's new since 0.3.2

**Snippets · Actions · Plugins · Settings**

- **Actions gets its own tab.** Clean up pasted text, format JSON or turn a CSV into a Markdown table. Chain steps under one shortcut, preview each result and press Backspace immediately to undo.
- **Make your own actions.** Edit built-ins, use plain text or regex replacements, or write JavaScript on supported devices. Choose the whole field, current line or text before the cursor. Share actions as `.expanda-actions.json`.
- **Snippets gets a visual editor.** Tap a variable to edit it, add alternate triggers and replies, or limit a snippet to specific apps. Try smart capitalization, relative dates, counters and nested snippets.
- **Snippet packs replace the old examples button.** Preview replies, dates and Markdown templates before installing. Import several files together, review conflicts and undo the batch in one step.

### Where things moved

- **Snippets → Test snippets** shows why a shortcut matched or failed.
- **Plugins** now houses **Clipboard history** (off by default) and **Usage statistics** (on by default, stored locally). Configure suggestions and inline search here too, or enable **Command Palette** and type `,,` in an editor.
- **Plugins** also includes Markdown Quick Capture, experimental image snippets, companion apps and Safe Mode. **Settings** lets you choose English, Spanish, French, German or Brazilian Portuguese.

### Reliability

Faster matching for large libraries, better cursor placement and Android 14+ text insertion, and more reliable URL and password detection. Espanso YAML edits survive restarts and imports. Strict export leaves out Android-specific metadata.

[Previous 0.4.0 preview](https://github.com/diegomarzaa/expanda/releases/tag/v0.4.0-beta)

### Contributors & Attribution
Special thanks to everyone who filed issues, contributed PRs, or inspired improvements in the 0.4 series.
`@sdjc84`, `@Crunchbits`, `@Narendraparidwal`, `@barccelo` ([`barccelo/expanda`](https://github.com/barccelo/expanda), GPLv3 — single-letter smart-case, test harness patterns, and local-PNG image snippet storage pattern), `@andersoal`, `@tamim282`, `@k3b`, `@hlecuanda`, `@taufanpr`, `@ahips`, `@shonilchi` (CSV import report, #1), `@dio985` (example snippets button, #7), and `@MitchSchwartz` (excluded-apps picker on Android 11+ in #13 and optional Git sync in #14, both still under review).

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
