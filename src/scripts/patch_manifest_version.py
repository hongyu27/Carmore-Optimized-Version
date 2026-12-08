#!/usr/bin/env python3
"""Patch versionName / versionCode inside a binary AndroidManifest.xml (AXML).

Only the string pool and the two manifest attributes are touched; all other
bytes of the manifest are preserved, so resources.arsc / smali / signatures of
the rest of the APK are unaffected.

Usage:
  python patch_manifest_version.py base.apk out_manifest.xml --version-name v1.0 --version-code 100
"""
import argparse
import os
import struct
import sys
import zipfile

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "lib"))
import axml  # noqa: E402


def patch_manifest(data: bytes, version_name: str, version_code: int) -> bytes:
    typ, hsz, _total = struct.unpack_from("<HHI", data, 0)
    if typ != 0x0003 or hsz != 8:
        raise ValueError("not an AXML chunk: type=0x%04x header=%d" % (typ, hsz))

    pos = hsz
    pool_off = pool_hsz = pool_size = None
    while pos + 8 <= len(data):
        ctyp, chsz, csize = struct.unpack_from("<HHI", data, pos)
        if csize <= 0:
            break
        if ctyp == 0x0001:
            pool_off, pool_hsz, pool_size = pos, chsz, csize
            break
        pos += csize
    if pool_off is None:
        raise ValueError("string pool not found")

    count, style_count, flags, str_start, style_start = struct.unpack_from("<IIIII", data, pool_off + 8)
    if style_start != 0 or style_count != 0:
        raise ValueError("string pools with styles are not supported")
    if flags & 0x100:
        raise ValueError("UTF-8 string pool is not supported by this script")

    strings, _ = axml.read_string_pool(data, pool_off)
    offsets = list(struct.unpack_from("<%dI" % count, data, pool_off + pool_hsz))
    data_start = pool_off + str_start
    data_region = data[data_start:pool_off + pool_size]

    enc = struct.pack("<H", len(version_name)) + version_name.encode("utf-16-le")
    new_offsets = offsets + [len(data_region)]
    new_strings_start = pool_hsz + 4 * (count + 1)
    body = b"".join(struct.pack("<I", o) for o in new_offsets) + data_region + enc
    new_pool_size = pool_hsz + len(body)
    pad = (-new_pool_size) % 4
    body += b"\x00" * pad
    new_pool_size += pad
    new_pool = struct.pack("<HHI", 0x0001, pool_hsz, new_pool_size) + struct.pack(
        "<IIIII", count + 1, 0, flags, new_strings_start, 0
    ) + body

    out = bytearray(data[:pool_off] + new_pool + data[pool_off + pool_size:])
    struct.pack_into("<I", out, 4, len(out))

    ver_index = count
    pos = hsz
    done = 0
    while pos + 8 <= len(out):
        ctyp, chsz, csize = struct.unpack_from("<HHI", out, pos)
        if csize <= 0:
            break
        if ctyp == 0x0102:
            ns_i, name_i, attr_start, attr_size, attr_count = struct.unpack_from("<IIHHH", out, pos + chsz)
            if strings[name_i] == "manifest":
                ap = pos + chsz + attr_start
                for _ in range(attr_count):
                    a_ns, a_name, a_raw, a_vsize, a_res0, a_dtype, a_data = struct.unpack_from(
                        "<IIIHBBI", out, ap
                    )
                    name = strings[a_name]
                    if name == "versionCode":
                        struct.pack_into("<I", out, ap + 16, version_code)
                        done |= 1
                    elif name == "versionName":
                        if a_dtype != 0x03:
                            raise ValueError("unexpected versionName type 0x%02x" % a_dtype)
                        struct.pack_into("<I", out, ap + 8, ver_index)
                        struct.pack_into("<I", out, ap + 16, ver_index)
                        done |= 2
                    ap += attr_size
            break
        pos += csize
    if done != 3:
        raise ValueError("versionCode/versionName attributes not both patched (0x%x)" % done)
    return bytes(out)


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("base_apk")
    ap.add_argument("out_manifest")
    ap.add_argument("--version-name", default="v1.0")
    ap.add_argument("--version-code", type=int, default=100)
    args = ap.parse_args()
    with zipfile.ZipFile(args.base_apk) as z:
        data = z.read("AndroidManifest.xml")
    patched = patch_manifest(data, args.version_name, args.version_code)
    open(args.out_manifest, "wb").write(patched)
    root, _ = axml.parse_axml(patched)
    attrs = {n: v for ns, n, v, raw in root["attrs"]}
    print("wrote %s (%d bytes); versionName=%s versionCode=%s" % (
        args.out_manifest, len(patched), attrs.get("versionName"), attrs.get("versionCode")))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
