"""V1.3 metadata, applied only after the checked 123 T2 changes."""
from hashlib import sha256
from pathlib import Path
import struct

VERSION_CODE = 124
VERSION_NAME = "V1.3"
_UPDATED = "67708e4ab541d9f3147f4f484831bcb47ac99934be72002e0253ae762fb3918d"


def manifest(landscape_xml: bytes) -> bytes:
    # build.manifest pins the T2 AXML, including the offsets of the UTF-16
    # string pool and versionCode. Keep each subsequent string at its own
    # original offset, and clear the unused tail of the shorter version name.
    result = bytearray(landscape_xml)
    name = VERSION_NAME.encode("utf-16-le")
    struct.pack_into("<H14s", result, 11932, len(name) // 2, name)
    struct.pack_into("<I", result, 12204, VERSION_CODE)
    if sha256(result).hexdigest() != _UPDATED:
        raise ValueError("Unexpected V1.3 AndroidManifest.xml")
    return bytes(result)


def patch(root: Path) -> set:
    label = f"{VERSION_NAME} ({VERSION_CODE})"
    # AboutActivity's localized resource already supplies the initial 'v'.
    # health123/usb123 are stable sample schemas shared by the two releases.
    replacements = {
        "com/unifiedconnect/app/AboutActivity.smali": [
            ('const-string v17, "1.2 R9 (123)"', f'const-string v17, "{label.removeprefix("V")}"'),
        ],
        "CarMoreDiagnostics.smali": [
            ('"CarMore V1.2 R9 (123) Android connection log\\nAndroid "',
             f'"CarMore {label} Android connection log\\nAndroid "'),
            ('"engine started version=123 sdk="', f'"engine started version={VERSION_CODE} sdk="'),
        ],
    }
    patched = {}
    for name, pairs in replacements.items():
        text = (root / name).read_text(encoding="utf-8")
        for old, new in pairs:
            if text.count(old) != 1:
                raise ValueError(f"Expected exactly one 123 version string in {name}: {old}")
            text = text.replace(old, new, 1)
        patched[name] = text
    for name, text in patched.items():
        (root / name).write_text(text, encoding="utf-8")
    return set(patched)
