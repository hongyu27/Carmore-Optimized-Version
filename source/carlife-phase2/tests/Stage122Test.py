"""Verify the final DEX observes a single USB pipe without retaining packet details."""
from pathlib import Path
import sys
import unittest


directory = Path(sys.argv.pop(1)) / 'com/carmore/carlife'
pipe = (directory/'UsbPipe.smali').read_text()
timing = (directory/'LinkTiming.smali').read_text()


def method(signature):
    return next(block.split('.end method')[0] for block in pipe.split('.method ')
                if signature in block.splitlines()[0])


class Stage122Test(unittest.TestCase):
    def test_session_scope(self):
        self.assertIn('private final timing:Lcom/carmore/carlife/LinkTiming;', pipe)
        self.assertIn('LinkTiming;-><init>(J)V', method(' <init>('))
        self.assertIn('->classify([BIJ)V', method(' body('))
        inspect = method(' classify(')
        self.assertLess(inspect.index('->answered:Z'), inspect.index('->firstVideo('))
        self.assertLess(inspect.index('->validReply('), inspect.index('->replied()V'))
        self.assertIn('stages at=first-video', inspect)
        self.assertIn('stages at=close end=', method(' end('))
        self.assertIn('LinkTiming;->outcome(', method(' end('))
        self.assertIn('LinkTiming;->channels(II)', method(' end('))

    def test_markers(self):
        for key in ('0x10004', '0x10008', '0x20001', ' sentMs=', ' replyMs=',
                    ' infoMs=', ' sizeMs=', ' videoMs=', ' mediaIn=', ' ttsIn=',
                    ' vrIn=', ' vrOut=', 'manual-exit', 'manual-retry',
                    'first-header-timeout', 'version-timeout', 'io-error', 'unknown'):
            self.assertIn(key, timing)

    def test_no_identities_or_io(self):
        for line in timing.splitlines():
            if line.startswith('.field '):
                self.assertIn(line.split(':')[-1], ['J', 'Z'])
                self.assertNotIn(' static ', line)
        for op in ('aput', '->sleep(', '->getDeviceName(', '->getSerialNumber(',
                   '->getMessage(', '->bulkTransfer(', '->getDeviceId(', 'Ljava/io/',
                   '->append([', 'Landroid/util/Log;', '->currentTimeMillis('):
            self.assertNotIn(op, timing)


if __name__ == '__main__':
    unittest.main()
