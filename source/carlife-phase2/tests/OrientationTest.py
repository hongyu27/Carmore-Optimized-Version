"""Read back the four pinned landscape activities without generating an APK."""
from pathlib import Path
import os
import sys
import unittest
from zipfile import ZipFile

HERE = Path(__file__).resolve().parents[1]
sys.path[:0] = [str(HERE), str(HERE.parent / 'src/scripts')]
from lib.axml import parse_axml
import version118
import build


class OrientationTest(unittest.TestCase):
    def setUp(self):
        base = os.environ.get('BASE') or HERE.parents[1] / 'delivery/V1.2-R2/CarMore-V1.2-R2-Release.apk'
        with ZipFile(base) as apk:
            self.original = apk.read('AndroidManifest.xml')

    def test_preserve_landscape_and_existing_window_change_handlers(self):
        data = version118.manifest(self.original)
        self.assertEqual(data, build.manifest(self.original, False))
        pages = {}
        for element in parse_axml(data)[1]:
            if element['tag'] != 'activity':
                continue
            attrs = {k: v for _, k, v, _ in element['attrs']}
            if 'screenOrientation' in attrs:
                pages[attrs['name']] = attrs['screenOrientation']
                self.assertEqual(0x480, int(attrs['configChanges'], 0) & 0x480)
        self.assertEqual({
            'com.unifiedconnect.app.UnifiedMainActivity': '0',
            'com.unifiedconnect.app.AboutActivity': '0',
            'com.baidu.carlifevehicle.CarlifeActivity': '0',
            'com.carmore.app.EngineHostActivity': '0',
        }, pages)


    def test_exactly_four_settings_pages_gain_only_the_existing_landscape_attribute(self):
        before = version118.manifest(self.original)
        after = build.manifest(self.original, True)
        self.assertEqual(len(before) + 4*20, len(after))
        expected = {'com.carmore.app.' + activity for activity in
                    ('SettingsActivity', 'TutorialActivity', 'DiagnosticsActivity', 'WirelessSettingsActivity')}
        original, elements = parse_axml(before)
        orientation = next(a for e in elements if e['tag'] == 'activity'
                           for a in e['attrs'] if a[1] == 'screenOrientation')
        seen = set()
        for e in elements:
            if e['tag'] != 'activity':
                continue
            attrs = {k:v for _,k,v,_ in e['attrs']}
            if attrs['name'] in expected:
                self.assertNotIn('screenOrientation',attrs)
                self.assertEqual(attrs['exported'],'false')
                e['attrs'].append(orientation)
                seen.add(attrs['name'])
        self.assertEqual(expected, seen)
        self.assertEqual(original, parse_axml(after)[0])
        for invalid in (self.original[:-1], after, before):
            with self.assertRaises(ValueError):
                build.manifest(invalid,True)


if __name__ == '__main__':
    unittest.main()
