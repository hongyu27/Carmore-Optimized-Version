#!/usr/bin/env python3
"""Prepare an unsigned CarMore test update from the 2026-12-11 P57 RC APK."""

import argparse
import hashlib
import re
import struct
import subprocess
import tempfile
import xml.etree.ElementTree as ET
from pathlib import Path
from zipfile import ZipFile

from lib.axml import parse_axml
from pack_apk import is_signing_entry


BASE_SHA256 = "cea0ab835e06c7ccf4ab504f66a70630537b090b5544b622ebeb478e2e5ed2e4"
ANDROID_URI = "http://schemas.android.com/apk/res/android"
ANDROID = "{" + ANDROID_URI + "}"
HOST = "com.carmore.app.EngineHostActivity"
USB_ACTION = "android.hardware.usb.action.USB_DEVICE_ATTACHED"
USB_RESOURCE = "res/xml/carmore_apple_usb.xml"


def replace(text, old, new, count=1):
    if text.count(old) != count:
        raise ValueError(f"unexpected number of occurrences for {old!r}")
    return text.replace(old, new)


def edit(path, transform):
    path.write_text(transform(path.read_text(encoding="utf-8")), encoding="utf-8")


def attributes(**values):
    return {ANDROID + key: value for key, value in values.items()}


def patch_manifest(resources):
    ET.register_namespace("android", ANDROID_URI)
    manifest_path = resources / "AndroidManifest.xml"
    tree = ET.parse(manifest_path)
    root = tree.getroot()
    application = root.find("application")
    host = application.find(f"activity[@{ANDROID}name='{HOST}']")
    extra = "uiMode locale density fontScale smallestScreenSize screenLayout layoutDirection keyboard"
    existing = host.get(ANDROID + "configChanges").split("|")
    host.set(ANDROID + "configChanges", "|".join(dict.fromkeys(existing + extra.split())))

    permission = root.get("package") + ".USB_PERMISSION_RESULT"
    offset = list(root).index(application)
    root.insert(offset, ET.Element("permission", attributes(name=permission, protectionLevel="signature")))
    root.insert(offset + 1, ET.Element("uses-permission", attributes(name=permission)))
    root.insert(offset + 2, ET.Element("uses-permission", attributes(name="android.permission.MANAGE_OWN_CALLS")))
    telecom = ET.SubElement(application, "service", attributes(
        name="com.shilapi.xcertplay.telecom.PhoneAudioConnectionService",
        permission="android.permission.BIND_TELECOM_CONNECTION_SERVICE",
        exported="true", process=":diplay",
    ))
    telecom_filter = ET.SubElement(telecom, "intent-filter")
    ET.SubElement(telecom_filter, "action", attributes(name="android.telecom.ConnectionService"))

    usb = ET.SubElement(application, "activity-alias", attributes(
        name="com.carmore.app.AppleUsbEntry", targetActivity=HOST, exported="true",
        permission="android.permission.MANAGE_USB",
    ))
    usb_filter = ET.SubElement(usb, "intent-filter")
    ET.SubElement(usb_filter, "action", attributes(name=USB_ACTION))
    ET.SubElement(usb, "meta-data", attributes(name=USB_ACTION, resource="@xml/carmore_apple_usb"))
    (resources / USB_RESOURCE).write_text(
        '<?xml version="1.0" encoding="utf-8"?>\n<resources>\n'
        '    <usb-device vendor-id="1452" />\n</resources>\n', encoding="utf-8",
    )
    config = resources / "apktool.yml"
    edit(config, lambda text: replace(text, "versionCode: 101", "versionCode: 114"))
    edit(config, lambda text: replace(text, "versionName: v1.1", "versionName: v1.1-R43"))
    root.set(ANDROID + "versionCode", "114")
    root.set(ANDROID + "versionName", "v1.1-R43")
    tree.write(manifest_path, encoding="utf-8", xml_declaration=True)


def patch_shell(decoded):
    # The original application adds a mode-switch overlay on most activities.
    shell = decoded / "smali/com/unifiedconnect/app/UnifiedApplication.smali"
    anchor = "    instance-of v0, p0, Lcom/carmore/app/DiagnosticsActivity;"
    exclusion = (
        "    instance-of v0, p0, Lcom/carmore/app/WirelessSettingsActivity;\n\n"
        "    if-nez v0, :cond_a\n\n"
    )
    edit(shell, lambda text: replace(text, anchor, exclusion + anchor))


def engine_outputs(path, base):
    with ZipFile(path) as engine, ZipFile(base) as shell:
        if [name for name in engine.namelist() if re.fullmatch(r"classes\d*\.dex", name)] != ["classes.dex"]:
            raise ValueError("expected a single release engine DEX")
        libraries = {name for name in shell.namelist() if name.startswith("lib/") and name.endswith(".so")}
        built = {name for name in engine.namelist() if name.startswith("lib/") and name.endswith(".so")}
        required = {name for name in libraries if name.endswith(("/libxcertplay_i2c.so",
                    "/liblocal_hotspot_radio.so", "/libspeex_echo.so"))}
        if not required or required - built:
            raise ValueError(f"missing engine native libraries: {sorted(required - built)}")
        i2c_class = b"com/shilapi/xcertplay/transport/CarMoreLinuxI2cNativeException\x00"
        if any(i2c_class not in engine.read(name) for name in required if name.endswith("/libxcertplay_i2c.so")):
            raise ValueError("rebuilt JNI libraries do not resolve the restored exception type")
        return {"classes3.dex": engine.read("classes.dex"), **{name: engine.read(name) for name in required}}


def repack(base, output, resources, decoded, engine_apk):
    replacements = {
        name: (directory / "build/apk" / name).read_bytes()
        for directory, names in [
            (resources, ["AndroidManifest.xml", "resources.arsc"]),
            (decoded, ["classes.dex"]),
        ]
        for name in names
    }
    replacements.update(engine_outputs(engine_apk, base))
    with ZipFile(base) as source, ZipFile(output, "w") as target:
        for info in source.infolist():
            if not is_signing_entry(info.filename):
                data = replacements[info.filename] if info.filename in replacements else source.read(info)
                target.writestr(info, data)
        target.write(resources / "build/apk" / USB_RESOURCE, USB_RESOURCE)
    return set(replacements)


def dex_class_names(dex):
    if not dex.startswith(b"dex\n") or len(dex) < 112:
        raise ValueError("invalid DEX header")
    _, strings, _, types = struct.unpack_from("<4I", dex, 56)
    count, definitions = struct.unpack_from("<2I", dex, 96)
    result = set()
    for index in range(count):
        item, = struct.unpack_from("<I", dex, definitions + 32 * index)
        descriptor, = struct.unpack_from("<I", dex, types + 4 * item)
        offset, = struct.unpack_from("<I", dex, strings + 4 * descriptor)
        while dex[offset] & 0x80:
            offset += 1
        result.add(dex[offset + 1:dex.index(0, offset + 1)].decode())
    return result


def verify_dex(apk):
    with ZipFile(apk) as archive:
        i2c_exception = "Lcom/shilapi/xcertplay/transport/CarMoreLinuxI2cNativeException;"
        shell = dex_class_names(archive.read("classes.dex")) | dex_class_names(archive.read("classes2.dex"))
        engine = dex_class_names(archive.read("classes3.dex"))
        overlap = shell & engine
        if overlap:
            raise ValueError(f"overlapping shell and engine classes: {sorted(overlap)[:10]}")
        required = {f"L{HOST.replace('.', '/')};", "Lcom/shilapi/xcertplay/telecom/PhoneAudioConnectionService;",
                    "Lcom/carmore/app/DiagnosticsActivity;", "Lcom/carmore/app/CarPlayDiagnostics;",
                    "Lcom/carmore/app/EngineKeepAliveService;"}
        if required - engine or i2c_exception not in engine:
            raise ValueError("missing a declared engine or JNI compatibility class")


def verify_manifest(apk):
    def attrs(node):
        return {name: value for _, name, value, _ in node["attrs"]}

    def named(nodes, tag, name):
        return next(node for node in nodes if node["tag"] == tag and attrs(node).get("name") == name)

    with ZipFile(apk) as archive:
        manifest, entries = parse_axml(archive.read("AndroidManifest.xml"))
        usb_filter, _ = parse_axml(archive.read(USB_RESOURCE))
    manifest_attrs = attrs(manifest)
    if (manifest_attrs["package"], manifest_attrs["versionCode"], manifest_attrs["versionName"]) != (
        "com.unifiedconnect.app", "114", "v1.1-R43",
    ):
        raise ValueError("patched APK has unexpected package or version fields")
    permission = manifest_attrs["package"] + ".USB_PERMISSION_RESULT"
    if int(attrs(named(entries, "permission", permission))["protectionLevel"], 0) != 2:
        raise ValueError("USB result permission must require matching signatures")
    named(entries, "uses-permission", permission)
    named(entries, "uses-permission", "android.permission.MANAGE_OWN_CALLS")
    host = attrs(named(entries, "activity", HOST))
    if host["exported"] != "false" or int(host["configChanges"], 0) & 0x40003FF4 != 0x40003FF4:
        raise ValueError("engine host export or configuration handling changed unexpectedly")
    telecom = named(entries, "service", "com.shilapi.xcertplay.telecom.PhoneAudioConnectionService")
    if attrs(telecom)["permission"] != "android.permission.BIND_TELECOM_CONNECTION_SERVICE":
        raise ValueError("Telecom service must require the system bind permission")
    alias = named(entries, "activity-alias", "com.carmore.app.AppleUsbEntry")
    if (attrs(alias)["targetActivity"], attrs(alias)["permission"]) != (HOST, "android.permission.MANAGE_USB"):
        raise ValueError("USB entry must be restricted to the system USB flow")
    named(alias["children"], "meta-data", USB_ACTION)
    devices = usb_filter["children"]
    if len(devices) != 1 or int(attrs(devices[0])["vendor-id"], 0) != 1452:
        raise ValueError("USB entry must match Apple devices only")


def build(base, output, apktool, zipalign, aapt2, engine_apk):
    if hashlib.sha256(base.read_bytes()).hexdigest() != BASE_SHA256:
        raise ValueError("expected the signed APK from the 2026-12-11 P57 RC delivery")
    if output.exists():
        raise FileExistsError(output)
    with tempfile.TemporaryDirectory(prefix="carmore-r35-", dir=output.parent) as directory:
        work = Path(directory)
        resources = work / "resources"
        decoded = work / "code"
        shell_only = work / "shell-code.apk"
        with ZipFile(base) as full, ZipFile(shell_only, "w") as shell:
            for name in ("AndroidManifest.xml", "resources.arsc", "classes.dex"):
                shell.writestr(name, full.read(name))
        apktool_command = ["java", "-jar", str(apktool)]
        options = ["-p", str(work / "framework"), "-j", "4"]
        for path, mode, input_apk in [(resources, "-s", base), (decoded, "-r", shell_only)]:
            subprocess.run([*apktool_command, "d", *options, mode, "--no-assets",
                            "-o", str(path), str(input_apk)], check=True)
        patch_manifest(resources)
        patch_shell(decoded)
        for path in (resources, decoded):
            subprocess.run([*apktool_command, "b", *options, "--no-apk", str(path)], check=True)
        raw = work / "unsigned.apk"
        aligned = work / "aligned.apk"
        expected = repack(base, raw, resources, decoded, engine_apk)
        subprocess.run([zipalign, "-P", "16", "-f", "4", raw, aligned], check=True)
        subprocess.run([zipalign, "-P", "16", "-c", "4", aligned], check=True)
        with ZipFile(base) as old, ZipFile(aligned) as new:
            unchanged = {name for name in old.namelist() if not is_signing_entry(name)} - expected
            if set(new.namelist()) != unchanged | expected | {USB_RESOURCE}:
                raise ValueError("unexpected ZIP entries in the patched APK")
            for name in unchanged:
                if old.read(name) != new.read(name):
                    raise ValueError(f"unexpected change to {name}")
        for apk in (base, aligned):
            with ZipFile(apk) as archive:
                if archive.testzip() is not None:
                    raise ValueError(f"ZIP integrity check failed for {apk}")
        verify_dex(aligned)
        verify_manifest(aligned)
        # Confirm all existing resource IDs and values survived, including the paths used by the base APK.
        def resource_lines(path):
            result = subprocess.run([aapt2, "dump", "resources", path], check=True,
                                    capture_output=True, text=True)
            return {re.sub(r"(type xml id=\d+) entryCount=\d+", r"\1", line)
                    for line in result.stdout.splitlines()}

        old_resources = resource_lines(base)
        new_resources = resource_lines(aligned)
        if old_resources - new_resources:
            raise ValueError(f"existing resources changed: {sorted(old_resources - new_resources)[:5]}")
        aligned.rename(output)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("base", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--apktool", type=Path, required=True)
    parser.add_argument("--zipalign", default="zipalign")
    parser.add_argument("--aapt2", default="aapt2")
    parser.add_argument("--engine-apk", type=Path, required=True, help="built enginehost release APK")
    args = parser.parse_args()
    build(args.base.resolve(), args.output.resolve(), args.apktool.resolve(), args.zipalign, args.aapt2,
          args.engine_apk.resolve())


if __name__ == "__main__":
    main()
