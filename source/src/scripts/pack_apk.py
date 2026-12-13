#!/usr/bin/env python3
"""Repack an APK from a base APK + replacement dex/manifest + optional assets.

Copies every entry from the base APK (dropping v1 signature files), replaces
classes.dex / AndroidManifest.xml when given, and appends extra assets.

Usage:
  python pack_apk.py base.apk out-unsigned.apk --dex classes.dex \
      [--manifest AndroidManifest_v1.0.xml] \
      [--asset assets/CarMore-CarPlayEngine.apk=CarMore-CarPlayEngine-minimal.apk]
"""
import argparse
import os
import zipfile


def is_signing_entry(name: str) -> bool:
    upper = name.upper()
    return upper.startswith("META-INF/") and (
        upper == "META-INF/MANIFEST.MF" or upper.endswith((".SF", ".RSA", ".DSA", ".EC"))
    )


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("base_apk")
    ap.add_argument("out_apk")
    ap.add_argument("--dex", required=True)
    ap.add_argument("--manifest")
    ap.add_argument("--asset", action="append", default=[], help="arcname=local_path")
    args = ap.parse_args()

    replacements = {"classes.dex": open(args.dex, "rb").read()}
    if args.manifest:
        replacements["AndroidManifest.xml"] = open(args.manifest, "rb").read()
    extras = []
    for spec in args.asset:
        arcname, local = spec.split("=", 1)
        extras.append((arcname, open(local, "rb").read()))

    if os.path.exists(args.out_apk):
        os.remove(args.out_apk)
    with zipfile.ZipFile(args.base_apk) as zin, zipfile.ZipFile(args.out_apk, "w") as zout:
        for e in zin.infolist():
            if is_signing_entry(e.filename):
                continue
            data = replacements.get(e.filename)
            if data is None:
                data = zin.read(e.filename)
            zi = zipfile.ZipInfo(e.filename, date_time=e.date_time)
            zi.compress_type = e.compress_type
            zi.external_attr = e.external_attr
            zout.writestr(zi, data)
        for arcname, data in extras:
            zi = zipfile.ZipInfo(arcname)
            zi.compress_type = zipfile.ZIP_DEFLATED
            zout.writestr(zi, data)
    print("wrote %s (%d bytes)" % (args.out_apk, os.path.getsize(args.out_apk)))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
