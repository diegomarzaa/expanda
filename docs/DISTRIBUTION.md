# Distribution & Store Packaging Guide (`foss` vs `play`)

Expanda uses two Gradle product flavors under `distribution` so both F-Droid/GitHub and Google Play builds come cleanly from the exact same codebase without compromising store compliance or open-source auditability.

## 1. Flavor Matrix

| Behavior / Capability | `foss` flavor (GitHub, F-Droid, Obtainium) | `play` flavor (Google Play) |
|---|---|---|
| `BuildConfig.DISTRIBUTION_FLAVOR` | `"foss"` | `"play"` |
| `INTERNET` / `ACCESS_NETWORK_STATE` / `QUERY_ALL_PACKAGES` | **Never declared** | **Never declared** |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Declared in `app/src/foss/AndroidManifest.xml` | **Not declared** (`ALLOW_DIRECT_BATTERY_EXEMPTION = false`) |
| Android 13+ sideload Restricted Settings banner/dialog | Shown (`SHOW_SIDELOAD_GUIDANCE = true`) | Hidden (`SHOW_SIDELOAD_GUIDANCE = false`) |
| Reproducible dependency block (`dependenciesInfo`) & `vcsInfo` | Stripped in `app/build.gradle.kts` | Stripped |
| Accessibility Service & Prominent Disclosure | Shown interactively prior to Android settings | Compliant in-app disclosure (`AccessibilityDisclosure`) |

## 2. Google Play AccessibilityService & Companion Strategy

Google Play closely scrutinizes two areas relevant to Expanda:
1. **`AccessibilityService` Policy:** Expanda strictly uses Accessibility events on-device for user-initiated shortcut detection and insertion across fields (`isPasswordField` skips passwords), shows a prominent in-app explanation before opening Settings, and omits battery-exemption intents or sideload instructions in the `play` flavor.
2. **Restricted / Privileged Capabilities (Companion Model):** Privileged tools, network AI helpers, or scripts that require extra permissions are intentionally excluded from `:app` and delegated to optional user-installed External Plugins implementing `PluginProtocol` v1 (`dev.diego.expanda.action.PLUGIN_PROVIDER`).

## 3. Verification Commands for Release Maintainers

```bash
# Build both debug/release APKs or AABs
./gradlew :app:assembleFossDebug :app:assemblePlayDebug
./gradlew :app:assembleFossRelease :app:bundlePlayRelease

# Verify zero banned permissions in merged manifests
rg -n "INTERNET|ACCESS_NETWORK_STATE|QUERY_ALL_PACKAGES|REQUEST_IGNORE_BATTERY_OPTIMIZATIONS" \
  app/build/intermediates/merged_manifest/fossDebug/processFossDebugMainManifest/AndroidManifest.xml \
  app/build/intermediates/merged_manifest/playDebug/processPlayDebugMainManifest/AndroidManifest.xml
```

Fastlane metadata lives under `fastlane/metadata/android/` and is automatically checked in `.github/workflows/ci.yml` (`short_description <= 80`, `changelogs/*.txt <= 500`, `full_description <= 4000`).

## 4. Refresh the store screenshots and demo

Use Linux with KVM, the Android SDK emulator, ADB, Python 3, ImageMagick, FFmpeg and DejaVu Sans. Install the AOSP image `system-images;android-34;default;x86_64` via SDK Manager. Set `ANDROID_HOME` and add platform-tools to PATH.

```bash
./gradlew :test-host:assembleDebug
scripts/media/refresh.sh /path/to/Expanda-foss-release.apk
```

The script starts its own headless AVD on port 5580 with synthetic snippets and no accounts. Use this AVD only for media. It enables accessibility there, records the test field and refreshes the English and Spanish Fastlane screenshots. The MP4s stay under `outputs/launch/`.

The README GIFs come from a separate take inside the AOSP Messaging app. On the same AVD, load `scripts/media/scenes.yml` as `base.yml`, turn on **All actions**, then run `scripts/media/scenes.py` with `LANGUAGE_TAG=en-US` and again with `es-ES`. Finish with `scripts/media/package-scenes.sh`.

 Review timing and language before sharing. The social clip does not cover the separate Play consent review.
