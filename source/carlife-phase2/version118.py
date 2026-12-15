"""Version fields for the 123 APK built from the pinned 116 shell."""
from hashlib import sha256
from pathlib import Path
import struct

VERSION_CODE = 123
VERSION_NAME = "V1.2 R9"
_ORIGINAL = "8994ffdfa78357e9838bdd9181fe1bbce34482e8ac97cda385848e84265ba544"
_UPDATED = "67797c839420291e0a1139a6ca0be8e4d4a9e68e20f584127e7363b7fa926b5d"


def manifest(original_bytes: bytes) -> bytes:
    # Fixed offsets are valid only for this exact 116 AXML. The two version names
    # have equal UTF-16 lengths, so all string indexes and offsets stay intact.
    if sha256(original_bytes).hexdigest() != _ORIGINAL:
        raise ValueError("Expected the official 116 AndroidManifest.xml")
    result = bytearray(original_bytes)
    result[11934:11948] = VERSION_NAME.encode("utf-16-le")
    struct.pack_into("<I", result, 12204, VERSION_CODE)
    if sha256(result).hexdigest() != _UPDATED:
        raise ValueError("Unexpected 123 AndroidManifest.xml")
    return bytes(result)


def patch(root: Path) -> set:
    label = f"{VERSION_NAME} ({VERSION_CODE})"
    # The 116 About resource 0x7f1200e2 already contains the prefix "当前版本 v".
    replacements = {
        "com/unifiedconnect/app/AboutActivity.smali": (
            '    const-string v17, "v1.0"',
            f'    const-string v17, "{label.removeprefix("V")}"',
        ),
        "CarMoreDiagnostics.smali": (
            '    const-string v2, "CarMore v1.0 Android connection log\\nAndroid "',
            f'    const-string v2, "CarMore {label} Android connection log\\nAndroid "',
        ),
    }
    patched = {}
    for name, (old, new) in replacements.items():
        text = (root / name).read_text(encoding="utf-8")
        if text.count(old) != 1:
            raise ValueError(f"Expected exactly one 116 version string in {name}")
        patched[name] = text.replace(old, new, 1)
    for name, text in patched.items():
        (root / name).write_text(text, encoding="utf-8")
    return set(patched)
