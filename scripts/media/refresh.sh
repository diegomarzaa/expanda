#!/usr/bin/env bash
# Run from any directory. Requires a built FOSS APK and :test-host:assembleDebug.
set -euo pipefail
cd "$(dirname "$0")/../.."
mkdir -p work outputs/launch
if adb devices | grep -q '^emulator-5580[[:space:]]'; then
  echo 'Port 5580 is occupied. Close that emulator first.' >&2
  exit 1
fi
scripts/media/emulator.sh >work/media-emulator.log 2>&1 &
pid=$!
cleanup() {
  if kill -0 "$pid" 2>/dev/null && adb -s emulator-5580 emu avd name | grep -qx 'ExpandaMedia'; then
    adb -s emulator-5580 emu kill
  fi
}
trap cleanup EXIT
for n in {1..120}; do
  kill -0 "$pid" || { tail work/media-emulator.log; exit 1; }
  if [[ "$(adb -s emulator-5580 shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]]; then break; fi
  sleep 2
done
scripts/media/prepare.sh "$@"
LANGUAGE_TAG=en-US python3 scripts/media/capture.py
python3 scripts/media/demo.py
LANGUAGE_TAG=es-ES python3 scripts/media/capture.py
scripts/media/package.sh
