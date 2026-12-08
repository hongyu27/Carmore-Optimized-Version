#!/usr/bin/env python3
"""Remove one activity's LAUNCHER intent-filter from a binary manifest and repack.

Used to turn the official DiPlay 0.2.22 APK into a headless engine APK: the
DiPlayActivity keeps `android:exported="true"` (so CarMore can start it by
explicit component) but is no longer shown in the launcher.

Only AndroidManifest.xml bytes change; every other ZIP entry is copied verbatim.

Usage:
  python axml_remove_launcher.py official.apk engine-unsigned.apk \
      --package com.shihab.diplay --activity com.shilapi.xcertplay.DiPlayActivity
"""
import argparse
import os
import re
import struct
import sys
import zipfile

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "lib"))
import axml  # noqa: E402


def attr_map(data, strings, chunk_off):
    ctyp, chsz, csize = struct.unpack_from("<HHI", data, chunk_off)
    ns_i, name_i, attr_start, attr_size, attr_count = struct.unpack_from("<IIHHH", data, chunk_off + chsz)
    ap = chunk_off + chsz + attr_start
    attrs = {}
    for _ in range(attr_count):
        a_ns, a_name, a_raw, a_vsize, a_res0, a_dtype, a_data = struct.unpack_from("<IIIHBBI", data, ap)
        nm = strings[a_name] if a_name < len(strings) else "?"
        val = strings[a_data] if a_dtype == 0x03 and a_data < len(strings) else a_data
        attrs[nm] = val
        ap += attr_size
    return attrs


def remove_launcher(data: bytes, activity: str) -> bytes:
    typ, hsz, _total = struct.unpack_from("<HHI", data, 0)
    if typ != 0x0003 or hsz != 8:
        raise ValueError("not an AXML chunk")
    strings, _ = axml.read_string_pool(data, hsz)
    pos = hsz
    stack = []
    target = None
    target_ifilter = None
    while pos + 8 <= len(data):
        ctyp, chsz, csize = struct.unpack_from("<HHI", data, pos)
        if csize <= 0:
            break
        if ctyp == 0x0102:
            name_i = struct.unpack_from("<I", data, pos + chsz + 4)[0]
            name = strings[name_i]
            attrs = attr_map(data, strings, pos)
            rec = {"name": name, "off": pos, "size": csize, "attrs": attrs, "children": []}
            if stack:
                stack[-1]["children"].append(rec)
            stack.append(rec)
        elif ctyp == 0x0103:
            node = stack.pop()
            node["end_off"] = pos
            node["end_size"] = csize
            if target is not None and target_ifilter is None and node["name"] == "intent-filter" and \
                    target.get("parent_is_target"):
                pass
            # identify the activity we are looking for
            if node["name"] == "activity" and node["attrs"].get("name") == activity:
                target = node
        pos += csize
    if target is None:
        raise ValueError("activity %r not found in manifest" % activity)
    # find an intent-filter child that contains LAUNCHER category
    def has_launcher(node):
        for cat in node["children"]:
            if cat["name"] == "category" and cat["attrs"].get("name") == "android.intent.category.LAUNCHER":
                return True
            if has_launcher(cat):
                return True
        return False
    for child in target["children"]:
        if child["name"] == "intent-filter" and has_launcher(child):
            target_ifilter = child
            break
    if target_ifilter is None:
        raise ValueError("no LAUNCHER intent-filter under %r" % activity)
    start = target_ifilter["off"]
    end = target_ifilter["end_off"] + target_ifilter["end_size"]
    out = bytearray(data[:start] + data[end:])
    struct.pack_into("<I", out, 4, len(out))
    return bytes(out)


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("apk_in")
    ap.add_argument("apk_out")
    ap.add_argument("--package", default="com.shihab.diplay")
    ap.add_argument("--activity", default="com.shilapi.xcertplay.DiPlayActivity")
    args = ap.parse_args()
    with zipfile.ZipFile(args.apk_in) as z:
        original = z.read("AndroidManifest.xml")
        patched = remove_launcher(original, args.activity)
        if os.path.exists(args.apk_out):
            os.remove(args.apk_out)
        with zipfile.ZipFile(args.apk_out, "w") as out:
            for e in z.infolist():
                data = patched if e.filename == "AndroidManifest.xml" else z.read(e.filename)
                zi = zipfile.ZipInfo(e.filename, date_time=e.date_time)
                zi.compress_type = e.compress_type
                zi.external_attr = e.external_attr
                out.writestr(zi, data)
    print("wrote %s: manifest %d -> %d bytes (launcher filter removed)" % (
        args.apk_out, len(original), len(patched)))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
