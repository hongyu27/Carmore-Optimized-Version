"""E5 checks against the reassembled APK classes."""
from Gesture121Test import method
import unittest


class Health123Test(unittest.TestCase):
    def test_lifecycle(self):
        self.assertEqual(method('CarMoreDiagnostics',' connected(').count('SessionHealth;->open(I)V'), 1)
        self.assertEqual(method('CarMoreDiagnostics',' disconnected(').count('SessionHealth;->closed()V'), 1)
        tick = method('CarMoreDiagnostics', ' checkMain(')
        self.assertGreater(tick.index('->cmSample()V'), tick.index('session checkpoint'))
        scan = method('CarMoreDiagnostics', ' cmSample(')
        self.assertLess(scan.index('->due()'), scan.index('Lcd;->C:Lcd;'))
        self.assertEqual(scan.count('->channel('), 6)
        self.assertEqual(scan.count(':Landroid/media/AudioTrack;'), 5)
        for field in ('->video(', '->tracks(', '->touch(', '->finish()', '->event(', '.catch Ljava/lang/RuntimeException;'):
            self.assertIn(field, scan)
        for write in ('iput', 'sput', 'monitor-enter', '->start(', '->stop(', '->release(', '->close(', '->a()Lv00;'):
            self.assertNotIn(write, scan)
        for cls in ('cd','ed','fd','b70','v00','qb2'):
            self.assertNotIn('L'+cls+';->', scan.split('->due()')[0])

    def test_guarded_owner_cleanup(self):
        page = method('com/baidu/carlifevehicle/CarlifeActivity',' onDestroy()V')
        self.assertLess(page.index('Lqb2;->cmDetach('), page.index('->W0:Z'))
        detach = method('qb2',' cmDetach(')
        self.assertEqual(detach.count('if-ne '),2)
        self.assertLess(detach.index('if-ne '),detach.index('Lqb2;->l()V'))
        self.assertLess(detach.rindex('if-ne '),detach.index('iput-object'))
        self.assertNotIn('Lqb2;->c()', detach)
        self.assertNotIn('->interrupt()',detach)
        self.assertEqual(detach.count('iput-object'),5)


if __name__ == '__main__':
    unittest.main()
