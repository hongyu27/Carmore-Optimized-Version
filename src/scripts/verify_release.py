#!/usr/bin/env python3
"""Release self-check for the CarMore v1.0 artifacts.

Checks (no Android device required):
  - package / versionName / versionCode of the built APK
  - classes.dex contains v1.0 and no legacy 0.2.10 string
  - bundled engine asset hash equals the standalone engine APK
  - all other ZIP entries equal the base CarMore APK except classes.dex /
    AndroidManifest.xml / signature files / added engine asset

Usage:
  python verify_release.py --base CarMore-0.2.10-release.apk \
      --apk CarMore-v1.0-DiPlay-bundled.apk \
      --engine CarMore-CarPlayEngine-minimal.apk
"""
import argparse
import hashlib
import zipfile

import sys, os
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "lib"))
import axml  # noqa: E402


def manifest_attrs(apk_path):
    with zipfile.ZipFile(apk_path) as z:
        root, _ = axml.parse_axml(z.read("AndroidManifest.xml"))
    return {n: v for ns, n, v, raw in root["attrs"]}


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--base", required=True)
    ap.add_argument("--apk", required=True)
    ap.add_argument("--engine")
    args = ap.parse_args()
    ok = True
    attrs = manifest_attrs(args.apk)
    print("manifest:", attrs)
    expected = {"package": "com.unifiedconnect.app", "versionName": "v1.0", "versionCode": "100"}
    for k, v in expected.items():
        if attrs.get(k) != v:
            print("FAIL", k, "=", attrs.get(k), "expected", v)
            ok = False
    with zipfile.ZipFile(args.apk) as z:
        dex = z.read("classes.dex")
    print("dex contains v1.0:", b"v1.0" in dex)
    print("dex contains 0.2.10:", b"0.2.10" in dex)
    ok = ok and b"v1.0" in dex and b"0.2.10" not in dex
    with zipfile.ZipFile(args.base) as zb, zipfile.ZipFile(args.apk) as za:
        for name in zb.namelist():
            if name.startswith("META-INF/") or name in ("classes.dex", "AndroidManifest.xml"):
                continue
            if name not in za.namelist():
                print("FAIL missing entry", name)
                ok = False
                continue
            if zb.read(name) != za.read(name):
                print("FAIL changed entry", name)
                ok = False
        engine = "assets/CarMore-CarPlayEngine.apk"
        if engine in za.namelist():
            data = za.read(engine)
            print("bundled engine sha256:", hashlib.sha256(data).hexdigest())
            if args.engine:
                local = open(args.engine, "rb").read()
                if data != local:
                    print("FAIL bundled engine differs from", args.engine)
                    ok = False
        elif args.engine:
            print("note: no bundled engine asset (shell-only APK)")
    print("OK" if ok else "FAILED")
    return 0 if ok else 1


if __name__ == "__main__":
    raise SystemExit(main())
