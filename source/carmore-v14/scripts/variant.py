"""Prepare the V1.4 mainline update from the pinned V1.3 APK.

Keep authorities, package identity, boot actions and the CarMore label intact.
"""
from hashlib import sha256
from struct import pack, unpack_from

PACKAGE = "com.unifiedconnect.app"
VERSION_CODE = 144
VERSION_NAME = "V1.4"
LABEL = "CarMore"

_ORIGINAL = {
    "AndroidManifest.xml": "67708e4ab541d9f3147f4f484831bcb47ac99934be72002e0253ae762fb3918d",
    "resources.arsc": "261770df2e2e251cc7413ac1c45162e9f4aacf9f876af9ff72d4fadca47b8985",
}

def _replace_once(data: bytes, before: bytes, after: bytes) -> bytes:
    if len(before) != len(after) or data.count(before) != 1:
        raise ValueError("Unexpected V1.3 resource layout or non-equal replacement size")
    return data.replace(before, after, 1)


def _utf16_entry(text: str) -> bytes:
    # Short ASCII-only strings in the binary XML's UTF-16 pool.
    return pack("<H", len(text)) + text.encode("utf-16le") + b"\0\0"


def _manifest(data: bytes) -> bytes:
    # Keep the original version slot and all subsequent string offsets.
    pool = unpack_from("<HHIIIIII", data, 8)
    if pool != (1, 28, 11952, 186, 0, 0, 772, 0):
        raise ValueError("Unexpected manifest UTF-16 pool")
    offsets = unpack_from("<186I", data, 8 + pool[1])
    if offsets != tuple(sorted(set(offsets))) or offsets[-2:] != (11152, 11172):
        raise ValueError("Unexpected manifest version slot")
    start = 8 + pool[6] + offsets[-2]
    slot = offsets[-1] - offsets[-2]
    old = _utf16_entry("V1.3").ljust(slot, b"\0")
    if data[start:start + slot] != old:
        raise ValueError("Unexpected version string or padding")
    data = _replace_once(data, old, _utf16_entry(VERSION_NAME).ljust(slot, b"\0"))

    # In the pinned manifest string #21 names android:versionCode. Match the entire
    # ResXMLTree_attribute (namespace, name, absent raw text, typed decimal value).
    attr = pack("<IIII", 168, 21, 0xFFFFFFFF, 0x10000008)
    return _replace_once(data, attr + pack("<I", 124), attr + pack("<I", VERSION_CODE))


def _resources(data: bytes) -> bytes:
    # About formats a numeric version, the CarLife page appends the complete
    # versionName. Preserve the UTF-8 pool offsets with one padding byte.
    data = _replace_once(data, b"v%1$s\0", b"V%1$s\0")
    return _replace_once(data, b"\x09\x09CarMore v\0", b"\x08\x08CarMore \0\0")


def transform(name: str, data: bytes) -> bytes:
    """Apply before any other resource changes. All inactive entries pass through."""
    if name in _ORIGINAL:
        if sha256(data).hexdigest() != _ORIGINAL[name]:
            raise ValueError(f"{name} must come from the original V1.3 (124) APK")
        return _manifest(data) if name == "AndroidManifest.xml" else _resources(data)
    return data
