"""Check the final DEX wait loop, keeping the original scanner in charge."""
from pathlib import Path
import sys
import unittest

root = Path(sys.argv.pop(1))


class Enum121Test(unittest.TestCase):
    def test_wait_loop(self):
        startup = (root / 'CarMoreAoaStartup.smali').read_text()
        wait = startup.split(' waitForAccessory(')[1].split('.end method')[0]
        self.assertIn('0x2ee0', wait)  # 12-second upper bound
        self.assertIn('0x12c', wait)  # 300-ms wait
        self.assertEqual(wait.count('->signalChange()V'), 2)
        self.assertEqual(wait.count('->getDeviceList()'), 1)
        self.assertEqual(wait.count('->priority('), 1)
        self.assertEqual(wait.count('->ignored('), 2)
        after = -1
        for marker in ('->canScan()', 'UsbEnumeration;->begin()', '->getDeviceList()',
                       '->priority(', '->ignored(', 'UsbEnumeration;->observe(',
                       '->ignored(', 'AOA accessory enumerated', '->signalChange()',
                       '->canScan()', 'UsbEnumeration;->wake()', '->signalChange()',
                       '->waitForChange(', 'AOA accessory enumeration timed out'):
            after = wait.index(marker, after + 1)
        for prohibited in ('->openDevice(', '->switchAccessory(', '->claimInterface(',
                           '->requestPermission(', '->controlTransfer(', '->setConfiguration('):
            self.assertNotIn(prohibited, wait)


if __name__ == '__main__':
    unittest.main()
