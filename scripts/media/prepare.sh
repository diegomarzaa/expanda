#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
a(){ adb -s emulator-5580 "$@"; }
[[ "$(a emu avd name | head -1 | tr -d '\r')" == ExpandaMedia ]] || exit 1
[[ "$(a shell getprop sys.boot_completed | tr -d '\r')" == 1 ]] || { echo "Wait for boot"; exit 1; }
a root
a wait-for-device
[[ "$(a shell id -u | tr -d '\r')" == 0 ]] || exit 1
pkg=dev.diego.expanda
a install -r "${1:-$(ls -t app/build/outputs/apk/foss/release/*-foss-release.apk | head -1)}"
a install -r test-host/build/outputs/apk/debug/test-host-debug.apk
dir=/data/user/0/$pkg/files/espanso-match
a shell am force-stop "$pkg"
uid=$(a shell stat -c %u /data/user/0/$pkg | tr -d '\r')
[[ "$uid" =~ ^[0-9]+$ ]] || exit 1
if ! a shell test -e "$dir/base.yml"; then
  a shell mkdir -p "$dir"
  a push scripts/media/sample.yml "$dir/base.yml"
  a shell chown "$uid:$uid" "$dir/.." "$dir" "$dir/base.yml"
  a shell restorecon -R "$dir"
fi
a shell settings put secure enabled_accessibility_services "$pkg/$pkg.service.ExpansionAccessibilityService"
a shell settings put secure accessibility_enabled 1
a shell settings put secure show_ime_with_hard_keyboard 0
for key in animator_duration_scale window_animation_scale transition_animation_scale; do a shell settings put global "$key" 0; done
a shell input keyevent KEYCODE_WAKEUP
a shell wm dismiss-keyguard
a shell am start -W -n "$pkg/.MainActivity"
