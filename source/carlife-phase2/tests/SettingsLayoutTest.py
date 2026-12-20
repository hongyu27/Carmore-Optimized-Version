"""Verify CarLife menu bindings after DEX reassembly. No UI test library in the app."""
import sys
import unittest
from pathlib import Path

root = Path(sys.argv.pop(1))
helper = 'com/carmore/carlife/SettingsLayout'


def source(name):
    return (root / (name + '.smali')).read_text(encoding='utf-8')


class SettingsLayoutTest(unittest.TestCase):
    def test_installed_after_existing_menu(self):
        page = source('l42')
        start = page.index('.method public final p(Landroid/view/LayoutInflater;')
        create = page[start:page.index('.end method', start)]
        pos = 0
        for step in ('CarMoreAndroidHotspotPreference;->bind(', 'CarMoreDiagnostics;->bindSettings(',
                     'SettingsMenu;->merge(', '->w0(I)V', helper+';->bind(', 'return-object'):
            pos = create.index(step, pos) + len(step)
        self.assertEqual(1, page.count(helper+';->bind('))
        self.assertEqual(2, page.count(helper+';->deviceRow('))
        self.assertEqual(1, page.count(helper+';->keys('))
        self.assertIn('CarMoreDiagnostics$SaveMenu;-><init>(', source('CarMoreDiagnostics'))

    def test_layout_only(self):
        code = source(helper)
        for term in ('->setMaxLines(', '->setEllipsize(', '->addRule(', '->getPaddingLeft()',
                     '->setMinimumHeight(', '->getWeightSum('):
            self.assertIn(term, code)
        for f in (root/helper).parent.glob('SettingsLayout*.smali'):
            text = f.read_text(encoding='utf-8')
            for term in ('->widthPixels:', '->heightPixels:', '->setOnClickListener(',
                         '->setOnLongClickListener(', '->postDelayed(', '->getSystemService(',
                         '->recreate(', '->startActivity(', 'LCarMoreProjectionRecovery;', 'Lv00;'):
                self.assertNotIn(term, text)


if __name__ == '__main__':
    unittest.main()
