"""Check that connection/Help chrome runs on the original fragment views."""
from pathlib import Path
import sys
import unittest

root = Path(sys.argv.pop(1))
helper = 'com/carmore/carlife/ConnectLayout'


def source(name):
    return (root / (name + '.smali')).read_text()


class ScreenTest(unittest.TestCase):
    def test_pages(self):
        for name, action in (('ac1', 'page'), ('ot0', 'help'), ('lg', 'title')):
            hook = 'L' + helper + ';->' + action + '(Landroid/view/View;)V'
            fragment = source(name)
            self.assertEqual(1, fragment.count(hook))
            method = fragment.split(hook, 1)[0].rsplit('.method ', 1)[-1]
            if action == 'title':
                self.assertIn('Llg;->H(', method)
            else:
                self.assertIn(' p(Landroid/view/LayoutInflater;', method)
                self.assertIn('return-object p1', fragment.split(hook)[1].split('.end method')[0])
        self.assertIn('WirelessPrompt;->bind(', source('ac1'))

    def test_layout_only(self):
        code = ''.join(f.read_text() for f in root.glob(helper + '*.smali'))
        for call in ('->setEllipsize(', '->setSingleLine(', '->setFillViewport(', '->getLineHeight()'):
            self.assertIn(call, code)
        for call in ('->startActivity(', '->setOnClickListener(', '->postDelayed(', 'Lr00;', 'Lv00;',
                     'Landroid/hardware/usb/', 'Landroid/media/', 'Ljava/lang/Thread;'):
            self.assertNotIn(call, code)


if __name__ == '__main__':
    unittest.main()
