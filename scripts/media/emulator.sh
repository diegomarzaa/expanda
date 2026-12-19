#!/usr/bin/env bash
# Dedicated, local AOSP emulator. No personal device or Play account involved.
set -euo pipefail
cd "$(dirname "$0")/../.."
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
export ANDROID_AVD_HOME="$PWD/work/media-avd"
image="${MEDIA_IMAGE:-$ANDROID_HOME/system-images/android-34/default/x86_64}"
if [[ -f "$PWD/work/media-sdk/system-images/android-34/default/x86_64/system.img" ]]; then
  image="$PWD/work/media-sdk/system-images/android-34/default/x86_64"
fi
[[ -f "$image/system.img" ]] || { echo "Install system-images;android-34;default;x86_64 with SDK Manager"; exit 1; }
avd="$ANDROID_AVD_HOME/ExpandaMedia.avd"
mkdir -p "$avd"
printf 'avd.ini.encoding=UTF-8\npath=%s\ntarget=android-34\n' "$avd" > "$ANDROID_AVD_HOME/ExpandaMedia.ini"
cat > "$avd/config.ini" <<CONFIG
AvdId=ExpandaMedia
abi.type=x86_64
hw.cpu.arch=x86_64
hw.cpu.ncore=2
hw.ramSize=1536
hw.lcd.width=1080
hw.lcd.height=1920
hw.lcd.density=420
hw.keyboard=yes
hw.gpu.enabled=yes
hw.gpu.mode=swiftshader_indirect
disk.dataPartition.size=3G
image.sysdir.1=$image/
tag.id=default
tag.display=Default
CONFIG
exec "$ANDROID_HOME/emulator/emulator" -avd ExpandaMedia -port 5580 -no-window -no-audio -no-snapshot -no-boot-anim -gpu swiftshader_indirect -camera-back none -camera-front none -no-metrics
