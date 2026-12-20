#!/usr/bin/env bash
# Offline host measurements. No app installation, APK assembly, signing or network access.
# Before running: source /workspace/android-tools/env.sh
# In DiPlay-engine, run :enginehost:compileDebugKotlin after changing Kotlin sources.
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_HOME:?Load the Android tool environment first}"
: "${GRADLE_USER_HOME:?Load the Android tool environment first}"
repo=${ROBOLECTRIC_REPO:-${CARMORE_TOOLS:-/workspace/android-tools}/java-home/.m2/repository}
cache="$GRADLE_USER_HOME/caches"
engine=../DiPlay-engine/enginehost
kotlin=build/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes
export A="${DISPLAY_APK:-$(pwd)/../../delivery/V1.3/CarMore-V1.3-Release.apk}"
# Check the signed display resources and select the matching set of helpers.
reference=fa5f4f95d2ec9af66f967a2badb71247f1bcf4ae5218ae771796a4cc00567356
t2=48a960f5603ba77e5887dd9354e4a355300a289f40641b8be08326e944542880
t2_wide=eb8905cfb04eecd3513d633e7e1393910f62a2e760b4801c1fd9991dd4016b44
t2_usb=9fb84e18699b5b609580debf3210b0711533d19a5aa95ee7d1d0994cd65d23b8
t2_projection=76f3bdd8acff7fbb3b413accebc6497e946fc66f42d9240db6a5aa720d90f798
v13=51215cd0400708a702d9ac530b0bd77f805dc1a250c98049984b4c82e5992fea
export CHECK_V13=0
wireless=java/com/carmore/carlife
actual=$(sha256sum "$A")
case "${actual%% *}" in
    "$v13") export CHECK_V13=1 CHECK_T2_MANIFEST=1; wireless=java-v13 ;;
    "$reference") export CHECK_T2_MANIFEST=0 ;;
    "$t2"|"$t2_wide"|"$t2_usb"|"$t2_projection") export CHECK_T2_MANIFEST=1 ;;
    *) echo "Unexpected package digest. Use the original 123, signed 123 T2 or signed V1.3." >&2; exit 1 ;;
esac
echo "Verified display resources: $A"
for name in DiagnosticsActivity HeadUnitReportView SettingsActivity TutorialActivity WirelessSettingsActivity; do
    bytecode="$engine/$kotlin/com/carmore/app/$name.class"
    if [[ ! -f "$bytecode" || "$engine/src/main/java/com/carmore/app/$name.kt" -nt "$bytecode" ]]; then
        echo "Missing or stale $name.class. Run :enginehost:compileDebugKotlin first." >&2
        exit 1
    fi
done

# Pinned development environment: Robolectric 4.17 and its transitive dependencies
# already in Gradle's local caches. Only Android test AARs are needed from transforms.
jars="$cache/modules-2/files-2.1"
libraries=(
    "$jars"/org.robolectric/*/{4.17,1.0.19}/*/*.jar
    "$jars"/org.ow2.asm/*/9.10.1/*/*.jar
    "$jars"/org.jetbrains.kotlin/kotlin-stdlib/2.3.20/*/*.jar
    "$jars"/com.google.guava/{guava/33.6.0-jre,failureaccess/1.0.3}/*/*.jar
    "$jars"/{junit,org.hamcrest,javax.inject,javax.annotation,org.conscrypt,com.ibm.icu,org.yaml,org.bouncycastle,com.almworks.sqlite4java}/*/*/*/*.jar
    "$cache"/9.5.0/transforms/*/transformed/{monitor-1.8.0,espresso-idling-resource-3.7.0,tracing-1.2.0}/jars/classes.jar
    "$ANDROID_HOME/platforms/android-37.0/android.jar"
    "$repo"/org/robolectric/android-all-instrumented/14-*/*.jar
)
for file in "${libraries[@]}"; do
    [[ -f "$file" ]] || { echo "Missing local test dependency: $file" >&2; exit 1; }
done
cp=$(IFS=:; echo "${libraries[*]}")
for module in enginehost shared common; do
    cp+=":../DiPlay-engine/$module/$kotlin"
done
out=$(mktemp -d)
trap 'rm -rf -- "$out"' EXIT
# Exercise the same binary XML used by the development build, without creating an APK.
export LANDSCAPE_XML="$out/AndroidManifest.xml"
python3 -B - <<'XML'
import os, pathlib, zipfile, build
with zipfile.ZipFile('../../delivery/V1.2-R2/CarMore-V1.2-R2-Release.apk') as z:
    generated = build.manifest(z.read('AndroidManifest.xml'), True, v13=os.environ['CHECK_V13']=='1')
if os.environ['CHECK_T2_MANIFEST'] == '1':
    with zipfile.ZipFile(os.environ['A']) as signed:
        actual = signed.read('AndroidManifest.xml')
    if generated != actual:
        raise ValueError('Signed manifest mismatch')
    generated = actual
pathlib.Path(os.environ['LANDSCAPE_XML']).write_bytes(generated)
XML
# Mirror the shell theme field, as in R42SoundDialogTest. This test double
# lives only in the temporary test directory, never in the production DEX.
echo 'public final class n8 { public static String a = "light"; }' > "$out/n8.java"
javac --release 8 -Xlint:-options -encoding UTF-8 -cp "$cp" -d "$out" "$out/n8.java" \
    java/com/carmore/carlife/{AudioOptions,SettingsMenu,HomeLayout,ConnectLayout,SettingsLayout,TouchGuard,TouchTiming,CarLifeProfiles,PictureLayout,DecodedOutput,PictureGesture}.java "$wireless"/{WirelessPrompt,WirelessExit}.java \
    tests/TouchAndroid/TouchMotionTest.java tests/{HomeLayoutMeasureTest,ConnectLayoutMeasureTest,SettingsLayoutMeasureTest,DiagMatrix,PictureLayoutTest,CarLifeProfilesTest,SettingsLandscapeTest}.java
ln -s "$repo"/org/robolectric/android-all-instrumented/*/*.jar "$out/"
if [[ $# -eq 0 ]]; then
    set -- com.carmore.carlife.{HomeLayoutMeasureTest,ConnectLayoutMeasureTest,SettingsLayoutMeasureTest,PictureLayoutTest,TouchMotionTest} com.carmore.app.{DiagMatrix,SettingsLandscapeTest}
fi
java -Xmx1200m -Duser.home="$out" -Drobolectric.usePreinstrumentedJars=true \
    -Drobolectric.offline=true -Drobolectric.dependency.dir="$out" -cp "$out:$cp" org.junit.runner.JUnitCore "$@"
