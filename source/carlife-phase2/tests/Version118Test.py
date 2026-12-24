"""Run with python3 -B tests/Version118Test.py. BASE can point to the original 116 APK."""
from hashlib import sha256
import os
from pathlib import Path
import sys
import tempfile
import unittest
from zipfile import ZipFile

HERE = Path(__file__).resolve().parents[1]
sys.path[:0] = [str(HERE), str(HERE.parent / "src/scripts")]
from lib.axml import parse_axml
import build
import version118
import version124


class VersionTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        base = os.environ.get("BASE") or HERE.parents[1] / "delivery/V1.2-R2/CarMore-V1.2-R2-Release.apk"
        with ZipFile(base) as apk:
            cls.original = apk.read("AndroidManifest.xml")

    def test_only_two_version_bytes_change_and_old_permissions_remain(self):
        new = version118.manifest(self.original)
        self.assertEqual(len(new), len(self.original))
        self.assertEqual([i for i, (a, b) in enumerate(zip(self.original, new)) if a != b],
                         [11946, 12204])
        self.assertEqual(sha256(new).hexdigest(),
                         "67797c839420291e0a1139a6ca0be8e4d4a9e68e20f584127e7363b7fa926b5d")
        before = parse_axml(self.original)[0]
        after = parse_axml(new)[0]
        attrs = {name: value for _, name, value, _ in after["attrs"]}
        self.assertEqual(attrs["package"], "com.unifiedconnect.app")
        self.assertEqual(attrs["versionCode"], "123")
        self.assertEqual(attrs["versionName"], "V1.2 R9")
        self.assertEqual(before["children"], after["children"])

    def test_enginehost_uses_the_current_release(self):
        gradle = (HERE.parent / "DiPlay-engine/enginehost/build.gradle.kts").read_text(encoding="utf-8")
        self.assertIn(f"versionCode = {version124.VERSION_CODE}\n", gradle)
        self.assertIn(f'versionName = "{version124.VERSION_NAME}"\n', gradle)

    def test_v13_preserves_all_t2_activities_permissions_and_package(self):
        old = build.manifest(self.original, development=True)
        new = build.manifest(self.original, v13=True)
        self.assertEqual(len(old), len(new))
        before, after = parse_axml(old)[0], parse_axml(new)[0]
        attrs = {name: value for _, name, value, _ in after["attrs"]}
        self.assertEqual(attrs["package"], "com.unifiedconnect.app")
        self.assertEqual(attrs["versionCode"], "124")
        self.assertEqual(attrs["versionName"], "V1.3")
        self.assertEqual(before["children"], after["children"])
        for tree in (before, after):
            tree["attrs"] = [a for a in tree["attrs"] if a[1] not in ("versionCode", "versionName")]
        self.assertEqual(before, after)
        for wrong in (old, new, self.original[:-1]):
            with self.assertRaises(ValueError):
                build.manifest(wrong, v13=True)

    def test_rejects_wrong_or_already_bumped_manifest(self):
        for wrong in (b"", self.original[:-1], version118.manifest(self.original)):
            with self.assertRaises(ValueError):
                version118.manifest(wrong)

    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.about = self.root / "com/unifiedconnect/app/AboutActivity.smali"
        self.log = self.root / "CarMoreDiagnostics.smali"
        self.about.parent.mkdir(parents=True)
        self.about.write_text('    const-string v17, "v1.0"\n', encoding="utf-8")
        self.log.write_text('    const-string v2, "CarMore v1.0 Android connection log\\nAndroid "\n',
                            encoding="utf-8")

    def test_about_resource_already_supplies_v_and_log_identifies_build(self):
        self.assertEqual(version118.patch(self.root),
                         {"com/unifiedconnect/app/AboutActivity.smali", "CarMoreDiagnostics.smali"})
        self.assertEqual(self.about.read_text(encoding="utf-8"),
                         '    const-string v17, "1.2 R9 (123)"\n')
        self.assertEqual(self.log.read_text(encoding="utf-8"),
                         '    const-string v2, "CarMore V1.2 R9 (123) Android connection log\\nAndroid "\n')

    def test_v13_about_log_and_startup_must_all_match(self):
        version118.patch(self.root)
        about = self.about.read_bytes()
        with self.assertRaises(ValueError):
            version124.patch(self.root)
        self.assertEqual(about, self.about.read_bytes())
        startup = '    const-string v3, "engine started version=123 sdk="\n'
        self.log.write_text(self.log.read_text() + startup)
        self.assertEqual(version124.patch(self.root),
                         {"com/unifiedconnect/app/AboutActivity.smali", "CarMoreDiagnostics.smali"})
        self.assertEqual(self.about.read_text(), '    const-string v17, "1.3 (124)"\n')
        self.assertEqual(self.log.read_text(),
                         '    const-string v2, "CarMore V1.3 (124) Android connection log\\nAndroid "\n'
                         '    const-string v3, "engine started version=124 sdk="\n')
        with self.assertRaises(ValueError):
            version124.patch(self.root)

    def test_build_modes_are_independent(self):
        hashes = {build.engine_hash(), build.engine_hash(True), build.engine_hash(v13=True),
                  build.engine_hash(u011=True)}
        self.assertEqual(len(hashes),4)
        for fingerprint in hashes:
            self.assertRegex(fingerprint, '^[a-f0-9]{64}$')
        self.assertEqual(build.engine_hash(v13=True, u011=True), build.U011_ENGINE)
        self.assertTrue(set(build.U011_MODULES).isdisjoint(
            build.MODULES + build.DEVELOPMENT + build.V13_MODULES))
        for development in (False, True):
            self.assertFalse(any(f.parent.name == 'java-v13' for f in build.helper_sources(development)))
        sources = build.helper_sources(v13=True)
        self.assertEqual(len({f.stem for f in sources}), len(sources))
        self.assertEqual({f.stem for f in sources if f.parent.name == 'java-v13'},
                         {'UsbCycle', 'UsbExit', 'WirelessExit', 'WirelessPrompt'})

    def test_connect_service_guard_is_v13_only(self):
        service = 'com/baidu/carlifevehicle/connect/ConnectService.smali'
        self.assertNotIn(service, build.expected_targets())
        self.assertNotIn(service, build.expected_targets(development=True))
        self.assertEqual(build.expected_targets(v13=True), build.expected_targets(True) | {service})

    def test_missing_or_duplicate_anchor_leaves_both_inputs_alone(self):
        about = self.about.read_bytes()
        log = self.log.read_bytes()
        for wrong in (b"", log * 2):
            self.log.write_bytes(wrong)
            with self.assertRaises(ValueError):
                version118.patch(self.root)
            self.assertEqual(self.about.read_bytes(), about)
            self.assertEqual(self.log.read_bytes(), wrong)


if __name__ == "__main__":
    unittest.main()
