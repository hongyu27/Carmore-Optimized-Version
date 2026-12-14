#!/usr/bin/env bash
# Reproduce the unsigned CarMore 116 application from the two published sources.
# No private key, signing, device access or installation is needed.
set -euo pipefail
umask 077
root="$(cd "$(dirname "$0")/../.." && pwd)"
delivery="$root/delivery"
r2="$delivery/V1.2-R2"
: "${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK}"
: "${JAVA_HOME:?Set JAVA_HOME to JDK 25}"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/build-tools/36.0.0:$PATH"
for tool in java apksigner zipalign python3 sha256sum unzip; do
    command -v "$tool" >/dev/null || { echo "Missing $tool" >&2; exit 1; }
done
cd "$delivery"
sha256sum -c - <<'SUMS'
780f596b05bf07e955315716aaeb4cfcbedfd4fced229ab650272110d2acaded  CarMore-v1.1-R32-Release.apk
044f48625b20aa1c2f06ea6bfc0d13d6c0d7f30276379aab14d9705fc2c2763e  CarMore-engine-source-R32.zip
e3891d07fd23d8a277e0129693e0a7ff19e24199cca0b6b291a4694f8584f9b6  V1.2-R2/CarMore-V1.2-R2-Release.apk
5bcde58a3cf158499b4188b59c2e07d8b0b90e912b35029dba4ee2b50bdda497  V1.2-R2/CarMore-engine-source-V1.2-R2.zip
SUMS
work="$(mktemp -d "${TMPDIR:-/tmp}/carmore116.XXXXXXXX")"
echo "Working directory: $work"
engine="DiPlay-engine/enginehost/build/outputs/apk/release/enginehost-release-unsigned.apk"
build_engine() {
    local archive="$1"
    shift
    unzip -q "$archive" -d "$work/build"
    (cd "$work/build" && sha256sum --quiet -c SHA256SUMS.txt)
    (cd "$work/build/DiPlay-engine" && bash gradlew :enginehost:assembleRelease --max-workers=1 --no-configuration-cache "$@")
}
# Native libraries embed source paths. Both builds must use the same directory.
build_engine "$delivery/CarMore-engine-source-R32.zip" "$@"
mv "$work/build" "$work/reference-103"
build_engine "$r2/CarMore-engine-source-V1.2-R2.zip" "$@"
unsigned="$work/CarMore-116.unsigned"
official="$r2/CarMore-V1.2-R2-Release.apk"
python3 -B "$work/build/src/scripts/update_r32_engine.py" "$delivery/CarMore-v1.1-R32-Release.apk" \
    "$work/reference-103/$engine" "$work/build/$engine" "$unsigned"
zipalign -c -P 16 4 "$unsigned"
apksigner verify --verbose --print-certs "$official"
python3 -B - "$unsigned" "$official" <<'PY'
import sys
from zipfile import ZipFile
def signed_metadata(name):
    n = name.upper()
    return n.startswith("META-INF/") and (n == "META-INF/MANIFEST.MF" or n.endswith((".RSA", ".SF", ".DSA", ".EC")))
with ZipFile(sys.argv[1]) as rebuilt, ZipFile(sys.argv[2]) as released:
    paths = [n for n in released.namelist() if not signed_metadata(n)]
    if len(paths) != 1273 or len(set(paths)) != len(paths) or paths != rebuilt.namelist():
        raise SystemExit("Unexpected APK entry list")
    for n in paths:
        if rebuilt.read(n) != released.read(n):
            raise SystemExit("Different entry: " + n)
    print("Verified all 1273 non-signature entries.")
PY
echo "Unsigned, for comparison only: $unsigned"
