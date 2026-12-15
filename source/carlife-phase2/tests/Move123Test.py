"""D5 assertions on the rebuilt DEX (also run Move123Probe on Android)."""
from pathlib import Path
import sys
import unittest

root = Path(sys.argv.pop(1))


def method(cls, signature):
    return next(b.split('.end method')[0] for b in
                (root / (cls + '.smali')).read_text().split('.method ')[1:]
                if ' ' + signature in b.splitlines()[0])


class Move123Test(unittest.TestCase):
    def ordered(self, text, *fragments):
        pos = 0
        for fragment in fragments:
            pos = text.index(fragment, pos) + len(fragment)

    def test_move_only(self):
        src = method('qb2', 'f(Landroid/view/MotionEvent;)V')
        self.ordered(src, '->getAction()', '->e(FZ)', '->e(FZ)', '->e(FZ)', '->e(FZ)',
                     '0x2', 'if-ne ', '->cmMove(', 'return-void', '->newBuilder()', '->a(Lnv;I)V')
        move = method('qb2', 'cmMove(')
        self.ordered(move, '->cmSocket:', '->sample(', 'monitor-enter', '->cmSocket:',
                     'if-ne ', '->peekLast()', '->cmMove:', '->merge(', '->addLast(', '->cmTrim(')
        for bad in ('->toByteArray(', '->newBuilder(', '->getSerializedSize(', '->cmSend('):
            self.assertNotIn(bad, move)

    def test_pressure(self):
        for name in ('a(Lnv;I)V', 'cmMove(', 'cmTrim('):
            block = method('qb2', name)
            self.assertNotIn('removeFirst(', block)
            self.assertNotIn('pollFirst(', block)
        self.ordered(method('qb2', 'cmTrim('), '0x20', '->iterator()', '->cmMove:',
                     'if-eqz ', '->remove()', '->depth(')

    def test_writer(self):
        self.ordered(method('s2', 'b()V'), '->pollFirst(', '->cmSocket:', 'monitor-exit',
                     '->cmPacket(', '->cmSend(')
        packet = method('qb2', 'cmPacket(')
        self.ordered(packet, '->cmMove:', 'Lpb2;->a:Lnv;', 'return-object',
                     '0x68001', '->setX(', '->setY(', '->setPointerx(', '->setPointery(',
                     '->setAction(', '->toByteArray(', '->b(I)', 'return-object')
        self.assertNotIn('monitor-enter', packet)
        self.assertIn('->m(Lnv;)', method('qb2', 'i(I)V'))


if __name__ == '__main__':
    unittest.main()
