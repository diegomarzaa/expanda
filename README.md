<div align="center">
  <img src="docs/expanda-readme-icon.png" width="112" alt="Expanda logo">
  <h1>Expanda</h1>
  <p><strong>Type a shortcut. Insert anything.</strong><br>A free, offline, text expander for Android that works across your apps.</p>

<p align="center">
    <a href="https://github.com/diegomarzaa/expanda/releases/tag/v0.4.1-beta"><img src="https://raw.githubusercontent.com/andOTP/andOTP/master/assets/badges/get-it-on-github.png" height="80" alt="Get Expanda 0.4.1 beta on GitHub"></a>
  </p>

  <p>
    <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPLv3-2ea44f.svg" alt="GPLv3 License"></a>
    <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&amp;logoColor=white" alt="Android 8.0 or newer">
    <img src="https://img.shields.io/badge/Internet_permission-none-5c6bc0" alt="No Internet permission">
    <img src="https://img.shields.io/badge/Ads_%26_analytics-none-5c6bc0" alt="No ads or analytics">
    <a href="https://ko-fi.com/diegomarza"><img src="https://img.shields.io/badge/Ko--fi-Support_Expanda-FF5E5B?logo=ko-fi&logoColor=white" alt="Support on Ko-fi"></a>
  </p>
  <p><strong><a href="https://github.com/diegomarzaa/expanda/releases/tag/v0.4.1-beta">Download 0.4.1 beta</a></strong> · <a href="CHANGELOG.md">What’s new</a> · <a href="https://github.com/diegomarzaa/expanda/releases/latest">Stable release</a> · <a href="https://github.com/diegomarzaa/expanda/discussions/20">Beta feedback</a></p>
</div>

Save a reply once and type it in a chat, email or note with a shortcut. Use an action to change text you’ve already written.

| Try this | What happens |
|---|---|
| Save `/mail` as a snippet | Type it to insert `diego@example.com` |
| Enable Command Palette and type `,,` | Find a snippet without leaving your editor |
| Run **Format JSON** | Indent pasted JSON with spaces or tabs |

> [!WARNING] 
> Expanda was built quickly for personal use with a lot of AI help. I'm not an Android developer, so the code has limited human review and bugs may remain. I'm sharing it in case others find it useful; reports and PRs welcome.

## See it in action

<table>
  <tr>
    <td align="center"><img src="docs/media/demo-overview.gif" width="300" alt="Using an Expanda snippet in another Android app"><br><strong>Use snippets anywhere</strong></td>
    <td align="center"><img src="docs/media/demo-create-snippet.gif" width="300" alt="Creating a snippet in Expanda"><br><strong>Create a snippet</strong></td>
  </tr>
</table>

## Get started

1. Download the **[0.4.1 beta APK](https://github.com/diegomarzaa/expanda/releases/download/v0.4.1-beta/Expanda-v0.4.1-beta-foss-release.apk)** for Android 8+. This beta updates the regular app. Export a backup first if you already use Expanda.
2. Enable Expanda in Android Accessibility. On Android 13+, you may need **App info → ⋮ → Allow restricted settings**.
3. Create a snippet or install a pack. Try the shortcut in a note. Press Backspace immediately to undo.

## Find your way around

- **Snippets** · Create templates with dates, forms and editable variables. Preview packs, import files together or open **Test snippets** to diagnose a shortcut.
- **Actions** · Find and replace text, chain edits or run JavaScript in an isolated sandbox on supported devices. Try the CSV-to-Markdown example.
- **Plugins** · Configure suggestions, Command Palette, clipboard history, statistics and Markdown capture. [Companion plugins](docs/PLUGINS.md) require separate approval.
- **Settings** · Choose a language, manage backups or link an Espanso folder. Import JSON, CSV, Texpand, Typing Hero or Espanso files and review conflicts before applying changes.

## Privacy and compatibility

Expanda uses Accessibility to detect shortcuts and insert text. It skips password fields. The app has no Internet permission, ads or analytics. Clipboard history is off by default. See [Privacy](PRIVACY.md) and [Permissions](PERMISSIONS.md).

Some browsers, WebViews and custom editors handle text differently. If a shortcut fails, compare it with **Test snippets** and [report the issue](https://github.com/diegomarzaa/expanda/issues/new?template=bug-report.yml) using sample text.

## Build and contribute

Use JDK 17 and Android SDK 36. Run `./gradlew :app:assembleFossDebug` to build **Expanda Dev** alongside the regular app.

[Build instructions](BUILDING.md) · [Distribution](docs/DISTRIBUTION.md) · [Contributing](CONTRIBUTING.md) · [Security](SECURITY.md)

## Motivation and credits

I started Expanda because I could not find an open-source, strictly offline Android text expander that covered Espanso-grade workflows.

Expanda draws inspiration and community fixes from [Typing Hero](https://typinghero.app/), [Expandroid](https://github.com/lochidev/Expandroid), and [`barccelo/expanda`](https://github.com/barccelo/expanda) (GPLv3 — smart-case refinements, local PNG snippet pattern, and edge-case tests), plus every contributor listed in [CHANGELOG.md](CHANGELOG.md). Expanda is an independent implementation and is not affiliated with Typing Hero, Expandroid, or Espanso.

## Support

If Expanda is useful to you, consider [buying me a coffee on Ko-fi](https://ko-fi.com/diegomarza).

## License

Expanda 0.3.0 and later are free software under [GNU GPLv3](LICENSE). If you distribute a modified build, you must provide its corresponding source under the same license. The published 0.2.0 release remains available under MIT.

Third-party assets: the editor's variable icons use a subset of Google's [Material Symbols](https://github.com/google/material-design-icons) font, licensed under the Apache License 2.0 (see `app/src/main/assets/licenses/MaterialSymbols-Apache-2.0.txt`).
