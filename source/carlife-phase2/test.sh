#!/usr/bin/env bash
# Run the host checks without including test stubs in the app.
set -euo pipefail
cd "$(dirname "$0")"
sdk="$ANDROID_HOME/platforms/android-37.0/android.jar"
test -f "$sdk"
src=java/com/carmore/carlife
out=$(mktemp -d)
trap 'rm -rf -- "$out"' EXIT
javac --release 8 -Xlint:-options -encoding UTF-8 -d "$out" -cp "$sdk" \
    "$src"/{Ducking,TouchGuard,TouchTiming,RouteStatus}.java \
    tests/{DuckingTest,RouteStatusTest,TouchTest}.java tests/Ducking/android/{media,os}/*.java
javac --release 8 -Xlint:-options -encoding UTF-8 -d "$out" "$src"/CarLifeProfiles.java tests/CarLifeProfilesTest.java
for name in DuckingTest RouteStatusTest TouchTest CarLifeProfilesTest; do
    java -cp "$out:$sdk" com.carmore.carlife."$name"
done
javac --release 8 -Xlint:-options -encoding UTF-8 -d "$out/usb" \
    "$src"/{UsbCycle,UsbPipe,UsbRearm,UsbExit,UsbEnumeration,VideoHealth,LinkTiming}.java tests/Usb{Pipe,Session,Rearm,Exit,Cycle,Enumeration}Test.java tests/VideoHealthTest.java tests/LinkTimingTest.java tests/usb/android/{os,app,content,hardware/usb}/*.java
java -cp "$out/usb" com.carmore.carlife.UsbPipeTest
java -cp "$out/usb" com.carmore.carlife.UsbRearmTest
java -cp "$out/usb" com.carmore.carlife.UsbSessionTest
java -cp "$out/usb" com.carmore.carlife.UsbExitTest
java -cp "$out/usb" com.carmore.carlife.UsbCycleTest
java -cp "$out/usb" com.carmore.carlife.UsbEnumerationTest
java -cp "$out/usb" com.carmore.carlife.VideoHealthTest
java -cp "$out/usb" com.carmore.carlife.LinkTimingTest
javac --release 8 -Xlint:-options -encoding UTF-8 -d "$out/routes" "$src"/AudioRouteLog.java tests/route122/*.java
java -cp "$out/routes" com.carmore.carlife.AudioRouteLogTest
javac --release 8 -Xlint:-options -encoding UTF-8 -d "$out/prompt" "$src"/PromptAudio.java tests/prompt122/*.java tests/usb/android/os/{Build,SystemClock}.java
java -cp "$out/prompt" com.carmore.carlife.PromptAudioTest
javac --release 8 -Xlint:-options -encoding UTF-8 -cp "$sdk" -d "$out/health" \
    "$src"/{SessionHealth,Move123,TouchTiming}.java tests/health123/*.java tests/usb/android/os/SystemClock.java
java -cp "$out/health:$sdk" com.carmore.carlife.HealthTest
java -cp "$out/health:$sdk" com.carmore.carlife.TouchTimingTest
python3 -B tests/FirstFrameTest.py
python3 -B tests/Version118Test.py
python3 -B tests/OrientationTest.py
python3 -B tests/HealthReport123Test.py
javac --release 8 -Xlint:-options -encoding UTF-8 -d "$out/wireless" "$src"/WirelessExit.java \
    tests/WirelessExitTest.java tests/wireless/android/content/Context.java tests/usb/android/os/SystemClock.java
java -cp "$out/wireless" com.carmore.carlife.WirelessExitTest
javac --release 8 -Xlint:-options -encoding UTF-8 -cp "$sdk" -d "$out/wifi_ui" \
    "$src"/{WirelessExit,WirelessPrompt}.java tests/wifi_ui/*.java tests/Ducking/android/os/{Handler,Looper}.java tests/usb/android/os/SystemClock.java
java -cp "$out/wifi_ui:$sdk" com.carmore.carlife.WirelessPromptTest
javac --release 8 -Xlint:-options -encoding UTF-8 -d "$out/retire" "$src"/{AudioRetirement,MusicWrite}.java tests/retire/*.java tests/usb/android/os/Build.java
java -cp "$out/retire" com.carmore.carlife.AudioRetirementTest
java -cp "$out/retire" com.carmore.carlife.MusicWriteTest
python3 -B tests/WirelessV13Test.py
