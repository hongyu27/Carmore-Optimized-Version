"""Resource-only, co-installable CarMore P1 variant of the verified V1.3 APK.

Keep fully qualified component class names, resource IDs, offsets and chunk sizes.
The generic DEX package literals are handled separately by the build script.
"""

from hashlib import sha256
from struct import pack, unpack_from

OLD_PACKAGE = "com.unifiedconnect.app"
PACKAGE = "com.unifiedconnect.p1t"
VERSION_CODE = 142
VERSION_NAME = "P1.17"
LABEL = "CarM-P1"

_ORIGINAL = {
    "AndroidManifest.xml": "67708e4ab541d9f3147f4f484831bcb47ac99934be72002e0253ae762fb3918d",
    "resources.arsc": "261770df2e2e251cc7413ac1c45162e9f4aacf9f876af9ff72d4fadca47b8985",
}

# The first entry is shared by the package and two activity taskAffinity attributes.
_IDENTITIES = (
    "",
    ".THEME_INTERNAL",
    ".USB_PERMISSION_RESULT",
    ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
    ".mode",
    ".androidx-startup",
)


def _replace_once(data: bytes, before: bytes, after: bytes) -> bytes:
    if len(before) != len(after) or data.count(before) != 1:
        raise ValueError("Unexpected V1.3 resource layout or non-equal replacement size")
    return data.replace(before, after, 1)


def _utf16_entry(text: str) -> bytes:
    # Short ASCII-only strings in the binary XML's UTF-16 pool.
    return pack("<H", len(text)) + text.encode("utf-16le") + b"\0\0"


def _manifest(data: bytes) -> bytes:
    # Launch the co-installed lab version manually. Do not compete at ignition.
    for action in ("android.intent.action.BOOT_COMPLETED", "android.intent.action.QUICKBOOT_POWERON"):
        data = _replace_once(data, _utf16_entry(action), _utf16_entry("p1local" + action[7:]))
    for suffix in _IDENTITIES:
        data = _replace_once(
            data, _utf16_entry(OLD_PACKAGE + suffix), _utf16_entry(PACKAGE + suffix)
        )
    # The 124 manifest has a 20-byte slot at pool index 184, with eight
    # unused bytes between the old terminator and index 185. Use two for
    # the extra digit. Preserve every offset, including the next label.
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
    # One ResTable_package follows the global UTF-8 string pool. Its name is a
    # fixed-width UTF-16 array. The label shares no strings with longer copy.
    root_size = unpack_from("<H", data, 2)[0]
    package = root_size + unpack_from("<I", data, root_size + 4)[0]
    if unpack_from("<H", data, package)[0] != 0x0200 or unpack_from("<I", data, package + 8)[0] != 0x7F:
        raise ValueError("Unexpected package header")
    start = package + 12
    if data[start:start + 256] != OLD_PACKAGE.encode("utf-16le").ljust(256, b"\0"):
        raise ValueError("Unexpected package name in resources.arsc")
    data = data[:start] + PACKAGE.encode("utf-16le").ljust(256, b"\0") + data[start + 256:]
    return _replace_once(data, b"\x07\x07CarMore\0", b"\x07\x07" + LABEL.encode("ascii") + b"\0")


def transform(name: str, data: bytes) -> bytes:
    """Apply before any other resource changes. All inactive entries pass through."""
    if name in _ORIGINAL:
        if sha256(data).hexdigest() != _ORIGINAL[name]:
            raise ValueError(f"{name} must come from the original V1.3 (124) APK")
        return _manifest(data) if name == "AndroidManifest.xml" else _resources(data)
    if name.endswith(".xml"):
        # No other XML in the verified input has a package literal. Refuse a
        # different input rather than blindly modifying its custom view names.
        if any(OLD_PACKAGE.encode(enc) in data for enc in ("utf-8", "utf-16le")):
            raise ValueError(f"Unreviewed package reference in {name}")
    return data
