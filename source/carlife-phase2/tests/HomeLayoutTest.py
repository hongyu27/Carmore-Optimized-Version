"""Check the picker wiring in the reassembled DEX, including the original tap targets."""
from pathlib import Path
import sys
import unittest

root = Path(sys.argv.pop(1))
home = 'com/carmore/carlife/HomeLayout'
launcher = 'com/unifiedconnect/app/UnifiedMainActivity'


def source(name):
    return (root / (name + '.smali')).read_text(encoding='utf-8')


class HomeLayoutTest(unittest.TestCase):
    def test_picker_only(self):
        activity = source(launcher)
        self.assertEqual(activity.count('L' + home + ';'), 2)
        self.assertIn('L' + home + ';-><init>(Landroid/content/Context;)V', activity)
        self.assertEqual(activity.count('Lrd2;-><init>'), 2)
        self.assertIn('->Q0:Landroid/widget/ScrollView;', activity)
        self.assertEqual(activity.count('SettingsEntryInstaller;->install('), 1)
        self.assertEqual(activity.count('StartupRouter;->applyIfNeeded('), 1)
        self.assertIn('->setContentDescription(', source('rd2'))

    def test_reuses_viewport_and_widgets(self):
        layout = source(home)
        self.assertIn('.super Landroid/widget/ScrollView;', layout)
        for item in ('->onMeasure(II)V', '->getSize(I)', '->setOrientation(I)',
                     '->lastWidth:I', '->lastHeight:I', '->fontScale:F'):
            self.assertIn(item, layout)
        for item in ('widthPixels', 'heightPixels', '->removeView', '->addView',
                     '->setOnClickListener', '->postDelayed(', '->startActivity',
                     '->recreate(', 'Ljava/lang/Thread;', '->setEnabled('):
            self.assertNotIn(item, layout)


if __name__ == '__main__':
    unittest.main()
