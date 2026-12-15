"""Inspect the actual reassembled APK. Runtime races are exercised by Repair123Probe."""
from pathlib import Path
import sys
import unittest

root = Path(sys.argv.pop(1))


def method(owner, name):
    for block in (root / (owner + '.smali')).read_text().split('.method ')[1:]:
        if ' ' + name in block.splitlines()[0]:
            return block.split('.end method')[0]
    raise AssertionError('missing ' + owner + '.' + name)


class Repair123Test(unittest.TestCase):
    def ordered(self, body, *items):
        start = 0
        for item in items:
            pos = body.find(item, start)
            self.assertGreaterEqual(pos, 0, item)
            start = pos + len(item)

    def test_send_bound_to_attempt_and_timestamp_published_first(self):
        send = method('s2', 'b()')
        self.ordered(send, '->pollFirst()', '->cmSocket:', '->activeSocketAttempt:',
                     '->nanoTime()', '->C0:J', '->Z:Z', 'monitor-exit', '->cmSend(',
                     '->Z:Z', '->activeSocketAttempt:', '->clear()', 'monitor-exit',
                     'Lqb2;->k(Lwk2;Ljava/util/concurrent/CountDownLatch;)V')

    def test_timer_claims_only_its_write_and_does_not_close_under_lock(self):
        timer = method('zb1', 'run()')
        self.assertNotIn('Lv00;->k:Lwk2;', timer)
        self.ordered(timer, '->C0:J', '0x1dcd6500', '->cmTimer:', '->cmTakeBlockedTouch(',
                     'if-eqz', 'Lwk2;->i()V', 'Carlife Connect Timeout 1')
        take = method('v00', 'cmTakeBlockedTouch(')
        self.ordered(take, 'monitor-enter', '->c:Ljava/lang/Object;', 'monitor-enter',
                     '->Y:Ljava/util/Timer;', 'if-ne', '->Z:Z', 'if-eqz', '->C0:J',
                     'cmp-long', 'if-nez', '->cmSocket:', 'if-eqz', 'Lv00;->k:',
                     'if-ne', 'iput-object', '->countProjectionChannels()', 'monitor-exit',
                     'monitor-exit')
        self.assertNotIn('->i()V', take)

    def test_wifi_repair_rejects_stale_work_before_close_or_throttle(self):
        begin = method('v00', 'beginWifiTouchRepair(')
        self.assertEqual(begin.count('Lv00;->activeSocketAttempt:'), 1)
        self.ordered(begin, 'monitor-enter', 'Lv00;->p:I', '0x5', 'Lr00;->i:Z',
                     '->activeSocketAttempt:', 'if-eqz', 'if-ne', 'Lv00;->k:',
                     'if-eqz', 'if-ne', 'iput-object', '->countProjectionChannels()',
                     'monitor-exit', 'if-eqz', 'if-eqz', 'Lwk2;->i()V')
        repair = method('qb2', 'k(')
        self.ordered(repair, '0x7d0', '->beginWifiTouchRepair(', 'if-eqz',
                     '->activeSocketAttempt:', 'if-ne', 'Lv00;->p:I', '0x5', 'if-ne',
                     'Lr00;->i:Z', 'if-eqz', 'iput-wide', '->D0:J',
                     '0x1388', '->connect(', '->installProjectionSocket(')
        self.assertNotIn('->resetIfCurrentSocket(', repair)

    def test_success_does_not_discard_first_fresh_down(self):
        repair = method('qb2', 'k(')
        self.ordered(repair, '->installProjectionSocket(', 'if-eqz', '->cmDropStaleTouches(')
        self.assertNotIn('->clear()', repair)
        drop = method('qb2', 'cmDropStaleTouches(')
        self.ordered(drop, 'monitor-enter', '->activeSocketAttempt:', 'if-ne',
                     '->cmSocket:', 'Lv00;->k:', 'if-eq', '->clear()', 'monitor-exit')


if __name__ == '__main__':
    unittest.main()
