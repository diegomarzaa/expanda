<div align="center">
  <img src="docs/expanda-readme-icon.png" width="112" alt="Expanda logo">
  <h1>Expanda</h1>
  <p><strong>Type a shortcut. Insert anything.</strong><br>A free, offline, text expander for Android that works across your apps.</p>

<p align="center">
    <a href="https://github.com/diegomarzaa/expanda/releases/latest"><img src="https://raw.githubusercontent.com/andOTP/andOTP/master/assets/badges/get-it-on-github.png" height="80"></a>
  </p>

  <p>
    <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPLv3-2ea44f.svg" alt="GPLv3 License"></a>
    <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&amp;logoColor=white" alt="Android 8.0 or newer">
    <img src="https://img.shields.io/badge/Internet_permission-none-5c6bc0" alt="No Internet permission">
    <img src="https://img.shields.io/badge/Ads_%26_analytics-none-5c6bc0" alt="No ads or analytics">
    <a href="https://ko-fi.com/diegomarza"><img src="https://img.shields.io/badge/Ko--fi-Support_Expanda-FF5E5B?logo=ko-fi&logoColor=white" alt="Support on Ko-fi"></a>
  </p>
</div>

Send custom messages with a trigger. Want to quickly type out the current date in a specific format? Or do you want your emojis to replace your triggers? You can do it all cross platform with espanso but now on android too with this app!

Expanda saves you from typing the same things over and over. 

Your email when someone asks for it. Your address for a delivery. Your IBAN when a friend owes you money. The WiFi password every time someone visits. Your phone number...

Expanda lets you save all of that behind a short shortcut. Type the shortcut anywhere: WhatsApp, Gmail, Chrome, Notes, a bank app, and it gets replaced instantly.

| You type | Expanda writes |
|---|---|
| `/mail` | `diego@example.com` |
| `/phone` | `+34 612 345 678` |
| `/addr` | `Calle Mayor 12, 3B, 28013 Madrid` |
| `/iban` | `ES91 2100 0418 4502 0005 1332` |
| `/wifi` | `WiFi: MiCasa · Password: welcome2024` |
| `/sorry` | `A random polite decline from a list of 3–4 you wrote` |
| `/today` | `Friday, 29 August 2026` |
| `/sig` | `Best regards, + your name + phone` |
| `/late15` (or `/late45`, etc.) | `Sorry, running 15 min late! 🙏` |

Set them up once. Save yourself thousands of taps.

> [!WARNING] 
> Expanda was built quickly for personal use with a lot of AI help. I'm not an Android developer, so the code has limited human review and bugs may remain. I'm sharing it in case others find it useful; reports and PRs welcome.

## See it in action

<table>
  <tr>
    <td align="center"><img src="docs/media/demo-overview.gif" width="300" alt="Using an Expanda snippet in another Android app"><br><strong>Use snippets anywhere</strong></td>
    <td align="center"><img src="docs/media/demo-create-snippet.gif" width="300" alt="Creating a snippet in Expanda"><br><strong>Create a snippet</strong></td>
  </tr>
</table>

<details>
<summary><strong>More screenshots</strong></summary>

<table>
  <tr>
    <td align="center"><img src="docs/media/snippets.jpg" width="230" alt="Expanda snippets screen"><br><strong>Snippets</strong></td>
    <td align="center"><img src="docs/media/template-editor.jpg" width="230" alt="Expanda template editor"><br><strong>Template editor</strong></td>
    <td align="center"><img src="docs/media/suggestion-popup.jpg" width="230" alt="Expanda suggestion popup"><br><strong>Suggestions</strong></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/media/actions-library.jpg" width="230" alt="Expanda action library"><br><strong>Actions</strong></td>
    <td align="center"><img src="docs/media/action-settings.jpg" width="230" alt="Expanda action shortcut settings"><br><strong>Action settings</strong></td>
    <td align="center"><img src="docs/media/settings.jpg" width="230" alt="Expanda settings screen"><br><strong>Settings</strong></td>
  </tr>
  <tr>
    <td align="center" colspan="3"><img src="docs/media/appearance.jpg" width="230" alt="Expanda appearance settings"><br><strong>Appearance</strong></td>
  </tr>
</table>

</details>

## Get started

1. Install the APK from [GitHub Releases](https://github.com/diegomarzaa/expanda/releases/latest) (Android 8.0+).
2. Open Expanda — it'll walk you through enabling the Accessibility service.
3. Create your first snippet and try it in WhatsApp.

> **Android 13+ sideload heads-up:** if Android blocks Accessibility, open **App info → ⋮ → Allow restricted settings**. Expanda tells you this in-app too.

## Features

**Everyday use**
- Works in any editable field, across all your apps (plus Android 14+ Accessibility IME support)
- Suggestion popup as you type, global Command Palette (`,,`), and configurable inline search (`#15`)
- Backspace right after an expansion to undo it
- Local **Clipboard** history tab with pinning, search, and automatic filtering of sensitive clips
- Quick Settings tile to pause/resume Expanda without opening the app

**Smart snippets & Offline Actions**
- Espanso-compatible templates: forms, dates with POSIX locales & relative offsets, clipboard, random picks, counters, UUIDs, and nested snippets — with `$|$` cursor placement
- Regex triggers with named captures, 3-way Case modes (*Exact*, *Ignore*, *Smart*), and 3-way App Scope (*All*, *Only in*, *Except*)
- Offline **Actions** catalog (case transforms, URL encode/decode, Base64, sorting, math evaluation, Quick Capture)
- **Diagnostic Playground** explaining step by step why a trigger matched or failed without recording sensitive text

**Plugins & snippet packs**
- Toggle built-in capabilities (*Suggestions*, *Command Palette*, *Text actions*, *Clipboard history*, *Quick Capture to Markdown*, opt-in *Usage Statistics*, experimental *Image Snippets*) with a single-tap **Safe Mode**
- External companion APK plugins (protocol v1) with explicit capability consent, SHA-256 certificate pinning and fault isolation — see [docs/PLUGINS.md](docs/PLUGINS.md)
- Categorized offline **snippet packs** with a YAML preview, plus declarative `.zip` packs

**Sync, backup & languages**
- Source-first Espanso YAML (`x_expanda:` round-trip fidelity + *Strict Espanso export* toggle) and bidirectional SAF folder sync
- Importers for **JSON backups**, **CSV**, **Texpand**, **Typing Hero**, and **Espanso Hub** with conflict diff previews, collision strategies, and persistent Undo
- Localized in **English, Spanish, French, German, and Brazilian Portuguese**

## Permissions and privacy

Expanda uses only the minimum Android capabilities needed to expand text offline on-device:

| Capability | Purpose |
|---|---|
| Accessibility service | Reads changes in active editable fields and replaces matching shortcuts. Password fields are ignored. |
| Battery optimization prompt (`foss` flavor only) | Opens Android battery settings in GitHub/F-Droid builds (`play` flavor omits `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`). |
| Vibration | Provides optional haptic feedback after an expansion. |

The Accessibility service is a special Android service capability rather than a network permission. Core Expanda **never** declares `INTERNET`, `ACCESS_NETWORK_STATE`, or `QUERY_ALL_PACKAGES`, so it has no accounts, analytics, or remote telemetry. See [PRIVACY.md](PRIVACY.md), [PERMISSIONS.md](PERMISSIONS.md), and [docs/DISTRIBUTION.md](docs/DISTRIBUTION.md).

## Compatibility and limitations

Expanda works in native `EditText` widgets, Jetpack Compose text inputs, and most WebView editors across Android 8.0–16+. For edge cases (such as Obsidian mobile Capacitor quirks on pre-API-34 devices, Chrome omnibox, or canvas editors like Google Docs), see the **Device Capabilities** card in Settings and open [Diagnostic Playground] to trace matching behavior live.

Please use the [bug report template](https://github.com/diegomarzaa/expanda/issues/new?template=bug-report.yml) for compatibility problems and use **Settings → Copy diagnostics** so private text stays off GitHub.

## Build from source & Test

You need JDK 17 and Android SDK API 36 installed (Gradle wrapper verifies its SHA-256 checksum automatically).

```bash
git clone https://github.com/diegomarzaa/expanda.git
cd expanda
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk

# Build FOSS (GitHub/F-Droid) or Google Play flavor APKs
./gradlew :app:assembleFossDebug :app:assemblePlayDebug

# Run unit tests, Robolectric contracts, benchmarks & lint
./gradlew :app:testFossDebugUnitTest :app:testPlayDebugUnitTest :app:lintFossDebug :app:lintPlayDebug

# Build the independent cross-app UI Automator :test-host module
./gradlew :test-host:assembleDebug :test-host:assembleDebugAndroidTest
```

Release signing uses a local, ignored `signing.properties` file. See [BUILDING.md](BUILDING.md), [AGENTS.md](AGENTS.md), and [docs/DISTRIBUTION.md](docs/DISTRIBUTION.md).

## Project status

Active development on **`0.4.0`** (`v0.4.0` branch): introduces the `O(L_max)` Reversed Suffix Trie engine, persistent `#18` Espanso workspaces, Obsidian-style modular plugin architecture, Diagnostic Playground, 5-language localization, FOSS/Play flavors, and the `:test-host` UI Automator suite.

See [CHANGELOG.md](CHANGELOG.md) for release history & contributor credits, and [SECURITY.md](SECURITY.md) for private vulnerability reports.

## Motivation and credits

I started Expanda because I could not find an open-source, strictly offline Android text expander that covered Espanso-grade workflows.

Expanda draws inspiration and community fixes from [Typing Hero](https://typinghero.app/), [Expandroid](https://github.com/lochidev/Expandroid), and [`barccelo/expanda`](https://github.com/barccelo/expanda) (GPLv3 — smart-case refinements, local PNG snippet pattern, and edge-case tests), plus every contributor listed in [CHANGELOG.md](CHANGELOG.md). Expanda is an independent implementation and is not affiliated with Typing Hero, Expandroid, or Espanso.

## Support

If Expanda is useful to you, consider [buying me a coffee on Ko-fi](https://ko-fi.com/diegomarza).

## Contributing

Bug reports, documentation improvements, localizations, plugin packs, and pull requests are welcome. Read [CONTRIBUTING.md](CONTRIBUTING.md) and [AGENTS.md](AGENTS.md) before opening a change.

## License

Expanda 0.3.0 and later are free software under [GNU GPLv3](LICENSE). If you distribute a modified build, you must provide its corresponding source under the same license. The published 0.2.0 release remains available under MIT.

Third-party assets: the editor's variable icons use a subset of Google's [Material Symbols](https://github.com/google/material-design-icons) font, licensed under the Apache License 2.0 (see `app/src/main/assets/licenses/MaterialSymbols-Apache-2.0.txt`).
