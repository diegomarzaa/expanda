#!/usr/bin/env bash
# Builds the foss debug APK, installs it on the connected device and keeps the
# Expanda accessibility service enabled. Some ROMs (HyperOS, One UI) drop the
# service from the enabled list when the app is updated; adb shell may write
# secure settings, so we add it back without going through the Settings UI.
set -euo pipefail

cd "$(dirname "$0")/.."
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
ADB="${ADB:-$ANDROID_HOME/platform-tools/adb}"
PKG="dev.diego.expanda.dev"
SERVICE="$PKG/dev.diego.expanda.service.ExpansionAccessibilityService"

if [[ "${1:-}" != "--no-build" ]]; then
  ./gradlew --console=plain :app:assembleFossDebug
fi

APK=$(ls -t app/build/outputs/apk/foss/debug/Expanda-v*-foss-debug.apk | head -1)
"$ADB" install -r "$APK"

current=$("$ADB" shell settings get secure enabled_accessibility_services | tr -d '\r')
[[ "$current" == "null" ]] && current=""
if [[ ":$current:" != *":$SERVICE:"* ]]; then
  updated="${current:+$current:}$SERVICE"
  "$ADB" shell settings put secure enabled_accessibility_services "$updated"
  echo "Accessibility service re-enabled."
fi
"$ADB" shell settings put secure accessibility_enabled 1

# Open the app without force-stopping it, so the bound service is not killed.
"$ADB" shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
echo "Installed $APK"
