#!/usr/bin/env python3
"""Prepare an unsigned 115 test build only from the pinned signed 103 and matching engines."""
import argparse
import hashlib
import struct
import subprocess
import tempfile
from pathlib import Path
from zipfile import ZipFile

from lib.axml import CHUNK_STR_POOL, CHUNK_XML_START_EL, parse_axml, read_string_pool
from pack_apk import is_signing_entry
from patch_p57rc import engine_outputs, verify_dex, verify_manifest

R32 = "780f596b05bf07e955315716aaeb4cfcbedfd4fced229ab650272110d2acaded"
R18 = "f2a67a4ef1298302c6a080773b66739b10291be2d949b7698c987af0a5f1a535"
MANIFEST = "AndroidManifest.xml"
VERSION_CODE = 115
VERSION_NAME = "V1.2 R1"


def version_only(data):
    # Keep every offset in the pinned UTF-16 pool, including when the new name is shorter.
    result = bytearray(data)
    pos = 8
    names = []
    updated = {}
    while pos < len(data):
        kind, header, length = struct.unpack_from("<HHI", data, pos)
        if length < 8:
            raise ValueError("invalid AXML chunk")
        if kind == CHUNK_STR_POOL:
            names, _ = read_string_pool(data, pos)
            offset_base = pos + header
            string_base = pos + struct.unpack_from("<I", data, pos + 20)[0]
        if kind == CHUNK_XML_START_EL:
            _, tag, start, stride, count = struct.unpack_from("<IIHHH", data, pos + header)
            if names[tag] != "manifest":
                raise ValueError("expected manifest root")
            for i in range(count):
                field = pos + header + start + i * stride
                _, name, raw, _, _, dtype, value = struct.unpack_from("<IIIHBBI", data, field)
                if names[name] == "versionCode" and dtype == 16 and value == 103:
                    updated["code"] = (field + 16, struct.pack("<I", 103), struct.pack("<I", VERSION_CODE))
                if names[name] == "versionName" and dtype == 3 and raw == value and names[value] == "v1.1-R32":
                    offset = string_base + struct.unpack_from("<I", data, offset_base + value * 4)[0]
                    old = struct.pack("<H", 8) + "v1.1-R32".encode("utf-16-le") + bytes(2)
                    encoded = VERSION_NAME.encode("utf-16-le")
                    new = struct.pack("<H", len(encoded) // 2) + encoded + bytes(2)
                    if len(new) > len(old) or data[offset:offset + len(old)] != old:
                        raise ValueError("unexpected manifest version slot")
                    updated["name"] = (offset, old, new.ljust(len(old), bytes(1)))
            break
        pos += length
    # Check every modified byte against the two known version slots.
    if set(updated) != {"name", "code"}:
        raise ValueError("missing original manifest version")
    expected = {}
    for offset, old, new in updated.values():
        if len(old) != len(new) or data[offset:offset + len(old)] != old:
            raise ValueError("unexpected manifest version field")
        expected.update({offset + i: b for i, (a, b) in enumerate(zip(old, new)) if a != b})
        result[offset:offset + len(old)] = new
    changed = {i: b for i, (a, b) in enumerate(zip(data, result)) if a != b}
    if len(result) != len(data) or changed != expected:
        raise ValueError("unexpected manifest changes")
    root, _ = parse_axml(bytes(result))
    attrs = {k: v for _, k, v, _ in root["attrs"]}
    if (attrs["versionCode"], attrs["versionName"]) != (str(VERSION_CODE), VERSION_NAME):
        raise ValueError("version did not round trip")
    return bytes(result)


def build(base, old_engine, new_engine, output, apksigner="apksigner", zipalign="zipalign"):
    if output.exists():
        raise FileExistsError(output)
    if hashlib.sha256(base.read_bytes()).hexdigest() != R32:
        raise ValueError("requires the original 103 APK from delivery")
    verified = subprocess.run([apksigner, "verify", "--print-certs", str(base)],
                              check=True, capture_output=True, text=True)
    if "certificate SHA-256 digest: " + R18 not in verified.stdout:
        raise ValueError("expected R18 signer")
    old = engine_outputs(old_engine, base)
    new = engine_outputs(new_engine, base)
    old_dex = old.pop("classes3.dex")
    new_dex = new.pop("classes3.dex")
    # A Kotlin-only update must not change the locally built JNI binaries.
    if len(old) != 12 or new != old or old_dex == new_dex:
        raise ValueError("expected identical local native libraries and a changed engine DEX")
    with ZipFile(new_engine) as engine:
        root, _ = parse_axml(engine.read(MANIFEST))
        attrs = {k: v for _, k, v, _ in root["attrs"]}
        if (attrs["versionName"], attrs["versionCode"]) != (VERSION_NAME, str(VERSION_CODE)):
            raise ValueError("expected V1.2 R1 release engine")
    with tempfile.TemporaryDirectory(dir=output.parent) as temp:
        raw, aligned = Path(temp) / "raw.apk", Path(temp) / "aligned.apk"
        with ZipFile(base) as original, ZipFile(raw, "w") as target:
            if old_dex != original.read("classes3.dex"):
                raise ValueError("reference engine does not reproduce 103")
            replace = {MANIFEST: version_only(original.read(MANIFEST)), "classes3.dex": new_dex}
            for item in original.infolist():
                name = item.filename
                if not is_signing_entry(name):
                    target.writestr(item, replace[name] if name in replace else original.read(item))
        subprocess.run([zipalign, "-P", "16", "-f", "4", raw, aligned], check=True)
        subprocess.run([zipalign, "-P", "16", "-c", "4", aligned], check=True)
        verify_dex(aligned)
        verify_manifest(aligned)
        with ZipFile(base) as original, ZipFile(aligned) as result:
            names = [n for n in original.namelist() if not is_signing_entry(n)]
            if result.namelist() != names or result.testzip():
                raise ValueError("unexpected APK contents")
            for name in names:
                if result.read(name) != (replace[name] if name in replace else original.read(name)):
                    raise ValueError("mismatch: " + name)
        aligned.rename(output)
        print("Verified", len(names) - 2, "unchanged entries. Unsigned V1.2 R1 requires local R18 signing.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for key in ("base", "old_engine", "new_engine", "output"):
        parser.add_argument(key, type=Path)
    parser.add_argument("--apksigner", default="apksigner")
    parser.add_argument("--zipalign", default="zipalign")
    build(**vars(parser.parse_args()))
