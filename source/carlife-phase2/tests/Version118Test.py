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
import version118


class Version123Test(unittest.TestCase):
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

    def test_enginehost_uses_the_same_release(self):
        gradle = (HERE.parent / "DiPlay-engine/enginehost/build.gradle.kts").read_text(encoding="utf-8")
        self.assertIn(f"versionCode = {version118.VERSION_CODE}\n", gradle)
        self.assertIn(f'versionName = "{version118.VERSION_NAME}"\n', gradle)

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
