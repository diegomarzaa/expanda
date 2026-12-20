<div align="center">
  <img src="docs/expanda-readme-icon.png" width="112" alt="Expanda logo">
  <h1>Expanda</h1>
  <p><strong>Type a shortcut. Get the full reply.</strong><br>Offline text expansion for Android with Espanso YAML support.</p>

  <p>
    <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPLv3-2ea44f.svg" alt="GPLv3 License"></a>
    <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&amp;logoColor=white" alt="Android 8.0 or newer">
    <img src="https://img.shields.io/badge/Internet_permission-none-5c6bc0" alt="No Internet permission">
    <img src="https://img.shields.io/badge/Ads_%26_analytics-none-5c6bc0" alt="No ads or analytics">
    <a href="https://ko-fi.com/diegomarza"><img src="https://img.shields.io/badge/Ko--fi-Support_Expanda-FF5E5B?logo=ko-fi&logoColor=white" alt="Support on Ko-fi"></a>
  </p>
  <p><strong><a href="https://github.com/diegomarzaa/expanda/releases/download/v0.4.1/Expanda-v0.4.1-foss-release.apk">Download Expanda 0.4.1</a></strong> · <a href="CHANGELOG.md">What’s new</a> · <a href="https://github.com/diegomarzaa/expanda/releases">All releases</a> · <a href="https://github.com/diegomarzaa/expanda/discussions/20">Feedback</a></p>
</div>

Save a reply, fill a template or clean up pasted text without leaving your editor. Keep your usual keyboard.

<p align="center">
  <img src="docs/media/expanda-beta.gif" width="45%" alt="Typing ;late in a messaging app inserts a full reply. Backspace restores the shortcut.">
  <img src="docs/media/expanda-form-action.gif" width="45%" alt="Typing ;meet opens a form and inserts the completed message. Typing ,uu changes it to uppercase.">
</p>

**Can you spare a minute?** Create `;demo` → `Running five minutes late.` in **Snippets**. Try it in a blank note, then press Backspace immediately. [Tell me whether you got the shortcut back](https://github.com/diegomarzaa/expanda/discussions/20). Include Android version, keyboard and editor. Please use fictional text.

## Get started

1. Download the **[0.4.1 APK](https://github.com/diegomarzaa/expanda/releases/download/v0.4.1/Expanda-v0.4.1-foss-release.apk)** for Android 8+. It installs over earlier versions and keeps your data. Export a backup first if you already use Expanda.
2. Enable Expanda in Android Accessibility. On Android 13+, you may need **App info → ⋮ → Allow restricted settings**.
3. Create a snippet or install a pack. Try the shortcut in a note. Press Backspace immediately to undo.

**Obtainium** · [Stable](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22dev.diego.expanda%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fdiegomarzaa%2Fexpanda%22%2C%22author%22%3A%22diegomarzaa%22%2C%22name%22%3A%22Expanda%22%7D) · [Include previews](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22dev.diego.expanda%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fdiegomarzaa%2Fexpanda%22%2C%22author%22%3A%22diegomarzaa%22%2C%22name%22%3A%22Expanda%22%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3Atrue%7D%22%7D). Both use the same package and signing key. Choose one channel.

<details>
<summary>Verify the APK or troubleshoot installation</summary>

Compare the file checksum with the .sha256 asset on the [release](https://github.com/diegomarzaa/expanda/releases/tag/v0.4.1). The signing certificate SHA-256 for 0.3.2 and later is `8f7453e5c2c8f8bcf6f8f11627f17d3f43f2356ccfbfc484ea0720de46f2d4a2`.

Some banking apps restrict access while an accessibility service is enabled. Follow your bank’s guidance. If necessary, turn off Expanda in Android Accessibility.

</details>

## Find your way around

- **Snippets** · Create templates with dates, forms and editable variables. Preview packs, import files together or open **Test snippets** to diagnose a shortcut.
- **Actions** · Find and replace text, chain edits or run JavaScript in an isolated sandbox on supported devices. Try the CSV-to-Markdown example.
- **Plugins** · Configure suggestions, Command Palette, clipboard history, statistics and **Quick notes** (beta), which save text to Markdown files in a folder you choose. [Companion plugins](docs/PLUGINS.md) require separate approval.
- **Settings** · Choose a language, manage backups or link an Espanso folder. Import JSON, CSV, Texpand, Typing Hero or Espanso files and review conflicts before applying changes.

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.jpg" width="30%" alt="Snippets list">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.jpg" width="30%" alt="Custom actions">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.jpg" width="30%" alt="Plugins">
</p>

## Privacy and compatibility

Expanda uses Accessibility to detect shortcuts and insert text. It skips password fields. The app has no Internet permission, ads or remote analytics. Clipboard history starts off. Local usage statistics start on and record the snippet ID, app package and time. Manage both in **Plugins**. See [Privacy](PRIVACY.md) and [Permissions](PERMISSIONS.md).

Some browsers, WebViews and custom editors handle text differently. If a shortcut fails, compare it with **Test snippets** and [report the issue](https://github.com/diegomarzaa/expanda/issues/new?template=bug-report.yml) using sample text.

I built Expanda for personal use with substantial AI assistance. Human review is limited. [Security reports](SECURITY.md) and code reviews are welcome.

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
