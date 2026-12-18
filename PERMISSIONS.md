# Permissions

Expanda requests only the minimum Android capabilities required for offline text expansion. It never declares `INTERNET`, `ACCESS_NETWORK_STATE`, `QUERY_ALL_PACKAGES`, location, camera, microphone, contacts, or account permissions.

## Accessibility service & API 34+ Accessibility IME

Android requires an Accessibility service (`ExpansionAccessibilityService`) for cross-app text expansion:

- Observe changes in the active editable field and identify matching triggers (`O(L_max)` on-device trie).
- Display floating suggestions, forms, choice pickers, clipboard picker, Command Palette (`;;`), or inline search (`#15`).
- Commit replacements via direct text replacement, compatibility clipboard paste fallback, or Android 14+ (`API 34+`) `FLAG_INPUT_METHOD_EDITOR` (`xml-v34`).

Expanda skips password fields (`isPassword` / password `inputType` class) and stops immediately when paused or inside excluded apps. Before opening system settings, Expanda presents a clear explanation (`AccessibilityDisclosure`).

### Restricted settings (Android 13+, `foss` flavor builds)

APKs installed outside Google Play may require opening **App info → ⋮ → Allow restricted settings** on Android 13+. Expanda only displays sideload-specific instructions in the `foss` flavor (`BuildConfig.SHOW_SIDELOAD_GUIDANCE = true`); the Google Play `play` flavor hides sideload copy cleanly.

## `android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` (`foss` flavor only)

- **FOSS builds (`foss`):** Declared in `app/src/foss/AndroidManifest.xml` so users on aggressive OEM skins (MIUI/HyperOS, One UI, ColorOS) can jump directly to unrestricted battery settings.
- **Google Play builds (`play`):** **Omitted completely** from the merged manifest (`ALLOW_DIRECT_BATTERY_EXEMPTION = false`) to maintain strict Play policy compliance; users are guided cleanly through standard App Info settings.

## Optional Experimental Helper IME (`ExpandaHelperImeService`)

An optional zero-QWERTY utility keyboard bundled for users who opt into `experimental.helper_ime` and enable it manually in Android Language & Input settings. Supports direct PNG insertion via `InputConnectionCompat.commitContent` without requesting extra manifest permissions.

## Plugin IPC Visibility (`dev.diego.expanda.action.PLUGIN_PROVIDER`)

Instead of `QUERY_ALL_PACKAGES`, Expanda uses scoped `<intent>` query discovery solely for companion APKs advertising `dev.diego.expanda.action.PLUGIN_PROVIDER`. Every external plugin remains disabled until explicit user consent and SHA-256 certificate pinning.

## Other Capabilities

- **`android.permission.VIBRATE`:** Optional haptic feedback on expansion (disabled by default).
- **`BIND_QUICK_SETTINGS_TILE`:** Quick Settings on/off tile (`ExpansionTileService`).
- **Storage Access Framework (SAF):** User-selected folder/document URIs only for Espanso YAML sync, Quick Capture Markdown notes, and import/export.
