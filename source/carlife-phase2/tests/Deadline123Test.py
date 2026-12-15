"""Final-DEX checks for the one-shot allocation timer shared by USB and Wi-Fi."""
from pathlib import Path
import sys
import unittest


root = Path(sys.argv.pop(1))
manager, task = ((root/(name+'.smali')).read_text() for name in ('v00', 'u00'))


def method(text, name):
    return next(block.split('.end method')[0] for block in text.split('.method ')[1:]
                if ' '+name+'(' in block.splitlines()[0])


def ordered(text, *parts):
    for part in parts:
        assert part in text, part
        text = text.split(part, 1)[1]


class Deadline123Test(unittest.TestCase):
    def test_both_callers_use_the_same_deadline(self):
        ordered(method(manager, 'e'), '->cmPublishAttempt(', '->getByName(',
                'CountDownLatch;-><init>(I)V', '->cmPublishAttempt(',
                'WifiParallelConnectWaiter', '->cmArmDeadline(')
        ordered(method(manager, 'h'), '->cmPublishAttempt(', 'Lwk2;->i()V')
        self.assertIn('Lv00;->e()V', method(manager, 'beginWifiProjection'))
        self.assertIn('Lv00;->e()V', method((root/'CarMoreAoaStartup.smali').read_text(), 'publishAccessory'))
        self.assertIn('Lv00;->e()V', (root/'r60.smali').read_text())
        assignments = [line for line in manager.splitlines()
                       if 'iput-object' in line and 'Lv00;->activeSocketAttempt:' in line]
        self.assertEqual(len(assignments), 1)

    def test_serialized_change_and_arm(self):
        ordered(method(manager, 'cmPublishAttempt'), 'Lr00;->a()', 'monitor-enter',
                'Lv00;->activeSocketAttempt:', 'Lv00;->n:', 'Timer;->cancel()', 'monitor-exit')
        ordered(method(manager, 'cmArmDeadline'), 'Lr00;->a()', 'monitor-enter',
                'Lv00;->activeSocketAttempt:', 'if-ne', 'Lv00;->n:', 'if-nez',
                'Lu00;-><init>', '0x2710', 'Timer;->schedule(', 'monitor-exit')

    def test_late_callback_cannot_reset_or_cancel_next_attempt(self):
        run = method(task, 'run')
        ordered(run, 'wifi video idle', 'USB projection timed out', 'Lr00;->c()V',
                'Lr00;->a()', 'monitor-enter', 'Lu00;->cmTimer:', 'Lv00;->n:', 'if-ne',
                'Lu00;->cmAttempt:', 'Lv00;->activeSocketAttempt:', 'if-ne',
                'Timer;->cancel()', 'Lr00;->i:Z', 'if-nez', 'Lv00;->l:I', 'if-lez',
                '0x6', 'if-ge', 'socket alloc timeout', 'Lr00;->c()V', 'monitor-exit')
        self.assertEqual(run.count('Timer;->cancel()'), 1)
        self.assertEqual(run.count('Lr00;->c()V'), 2)


if __name__ == '__main__':
    unittest.main()
