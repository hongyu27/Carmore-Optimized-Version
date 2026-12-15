#!/usr/bin/env bash
# Tests a pre-installed APK in a private Android 7.0 emulator. Does not install or launch the app.
set -euo pipefail
cd "$(dirname "$0")/../.."
mode="${1:-patched}"
[[ $mode == patched || $mode == original || $mode == ui ]]
[[ $ANDROID_SERIAL =~ ^emulator-[0-9]+$ ]]
device=(adb -s "$ANDROID_SERIAL")
shell() { "${device[@]}" shell "$@"; }
[[ $(shell getprop ro.kernel.qemu | tr -d '\r') == 1 ]]
[[ $(shell getprop ro.build.version.sdk | tr -d '\r') == 24 ]]
apk=$(shell pm path com.unifiedconnect.app | tr -d '\r' | sed 's/^package://')
[[ $apk =~ ^/data/app/com\.unifiedconnect\.app-[0-9]+/base\.apk$ ]]
sdk="$ANDROID_HOME/platforms/android-37.0/android.jar"
tmp=$(mktemp -d)
remote=/data/local/tmp/carmore-${tmp##*/}
shell mkdir "$remote"
trap 'rm -rf -- "$tmp"; shell rm -f "$remote/check.jar" "$remote/test.264" "$remote/offline.png" "$remote/dual.png" "$remote/single.png" "$remote/narrow.png" "$remote/switch-light.png" "$remote/switch-dark.png"; shell rmdir "$remote"' EXIT
mkdir "$tmp/types" "$tmp/probes"
javac -proc:none --release 8 -Xlint:-options -cp "$sdk" -d "$tmp/types" \
    java/com/carmore/carlife/{FirstFrame,Ducking,AudioOptions,RouteStatus,RoutePanel}.java tests/emulator/stub/*.java
javac -proc:none --release 8 -Xlint:-options -cp "$tmp/types:$sdk" -d "$tmp/probes" \
    tests/emulator/*.java tests/AudioUi/PanelProbe.java
d8 --min-api 24 --release --lib "$sdk" --classpath "$tmp/types" \
    --output "$tmp/check.jar" "$tmp"/probes/*.class "$tmp"/probes/com/carmore/carlife/*.class
"${device[@]}" push "$tmp/check.jar" "$remote/check.jar"
probe() {
    local expected=$1
    shift
    timeout 90 "${device[@]}" shell "CLASSPATH=$remote/check.jar:$apk app_process /system/bin $*" \
        | tr -d '\r' | tee "$tmp/result"
    grep -q "^COMPLETE $expected\( \|$\)" "$tmp/result"
}
if [[ $mode == ui ]]; then
    probe 4 com.carmore.carlife.PanelProbe "$remote"
    probe 2 Switch122Probe "$remote"
    if [[ -n "${2:-}" ]]; then
        mkdir -p "$2"
        for name in offline dual single narrow switch-light switch-dark; do
            "${device[@]}" pull "$remote/$name.png" "$2/$name.png"
        done
    fi
elif [[ $mode == original ]]; then
    probe 11 CmProbe original
    probe 10 FocusProbe original
else
    probe 39 Usb118Probe
    probe 7 UsbStop121Probe
    probe 9 Log119Probe "$remote"
    probe 6 Bridge123Probe
    probe 11 Move123Probe
    probe 10 Repair123Probe
    probe 8 Deadline123Probe
    probe 7 Health123Probe
    probe 17 CmProbe patched
    probe 10 FocusProbe patched
    probe 18 ApkProbe
    ffmpeg -v error -f lavfi -i color=c=blue:size=64x64:rate=1 -frames:v 1 \
        -pix_fmt yuv420p -c:v libx264 -tune zerolatency -profile:v baseline -f h264 "$tmp/test.264"
    "${device[@]}" push "$tmp/test.264" "$remote/test.264"
    probe 6 ApkProbe "$remote/test.264"
fi
