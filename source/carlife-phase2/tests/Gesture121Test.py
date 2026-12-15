"""D6 checks against baksmali output of the assembled DEX, not source substitution."""
import sys
from pathlib import Path
import unittest

root = Path(sys.argv.pop(1))


def method(name, sig):
    blocks = (root/(name + '.smali')).read_text().split('.method ')[1:]
    return next(b.split('.end method')[0] for b in blocks if sig in b.splitlines()[0])


class Gesture121Test(unittest.TestCase):
    def ordered(self, text, *fragments):
        pos = 0
        for fragment in fragments:
            pos = text.index(fragment, pos) + len(fragment)

    def test_reset(self):
        self.ordered(method('qb2',' l()V'), '->cmReset(', 'Ljava/util/Timer;->cancel(')
        self.ordered(method('qb2',' d(Z)V'), '->l()V', '->add(')
        reset = method('qb2',' cmReset(')
        self.ordered(reset, 'monitor-enter', 'ArrayDeque;->clear()', '->cmSocket:',
                     'monitor-exit', 'Lsr0;->b()V', 'TouchGuard;->reset(')
        for bad in ('->m(Lnv;)', '->k(Lnv;)', '->f(Landroid/view/MotionEvent;)', '->sleep('):
            self.assertNotIn(bad, reset)
        self.ordered(method('qb2',' cmRoute('), 'Lv00;->k:', '->cmSocket:', 'if-eq ',
                     '->cmReset(', 'TouchGuard;->filter(', '->f(Landroid/view/MotionEvent;)',
                     'GestureDetector;->onTouchEvent(')
        screen = (root/'com/baidu/carlifevehicle/CarlifeActivity.smali').read_text()
        self.ordered(screen, 'Lsr0;-><init>()V', 'Lqb2;->cmLegacy:Lsr0;',
                     'GestureDetector;-><init>(Landroid/content/Context;')

    def test_late_queue_item(self):
        writer = method('s2',' b()V')
        self.ordered(writer, '->pollFirst()', 'Lqb2;->cmSocket:', 'monitor-exit',
                     'Lqb2;->cmSend(', 'if-gez ', 'monitor-enter', '->cmSocket:',
                     'if-ne ', 'Lv00;->k:', '->clear()', 'monitor-exit',
                     'Lqb2;->k(Lwk2;Ljava/util/concurrent/CountDownLatch;)V')
        self.assertNotIn('->m(Lnv;)',writer)
        send = method('qb2',' cmSend(')
        self.ordered(send, '->cmSocket:', 'if-ne p1, v0', 'Lv00;->k:',
                     'if-ne p1, v0', 'if-eqz p1', '{p1, p2}, Lwk2;->k(Lnv;)I')
        self.assertNotIn('monitor-enter',send)
        self.assertIn('->addLast(',method('qb2',' a(Lnv;I)V'))

    def test_original_timer_only(self):
        self.ordered(method('rr0',' <init>('), 'Lsr0;->c:', 'Lrr0;->cmTimer:',
                     'Lqb2;->cmSocket:', 'Lrr0;->cmSocket:')
        alarm = method('rr0',' run()V')
        self.ordered(alarm, '->cmTimer:', 'if-ne ', 'Lsr0;->d:Lrr0;', 'if-ne ',
                     'Timer;->cancel()', '->cmSocket:', '->cmUp(', 'Lsr0;->d:Lrr0;',
                     'if-ne ', 'Lsr0;->X:Z')
        self.assertNotIn('Lsr0;->b()',alarm)
        self.assertNotIn('->m(Lnv;)',method('qb2',' cmUp('))
        self.assertIn('->cmSend(',method('qb2',' cmUp('))
        self.assertIn('->cmUp(',method('qb2',' h(FF)V'))
        self.assertIn('Lv00;->m(Lnv;)',method('qb2',' i(I)V'))  # hardware keys untouched


if __name__ == '__main__':
    unittest.main()
