"""U011. Check the actual assembled CarLife DEX alongside Move123Test."""
from pathlib import Path
import re
import sys
import unittest

ROOT = Path(sys.argv.pop(1))


def method(owner, name):
    text = (ROOT / (owner + '.smali')).read_text()
    part = next(b for b in text.split('.method ')[1:] if ' ' + name + '(' in b.splitlines()[0])
    return part.split('.end method')[0]


def ordered(body, *tokens):
    for token in tokens:
        if token not in body:
            raise AssertionError('Missing or out of order: ' + token)
        body = body.split(token, 1)[1]


def dispatch(raw):
    """Follow the assembled branch targets from the end of the coordinate mapping."""
    body = method('qb2', 'f').split('->e(FZ)I')[-1]
    code = [s.strip() for s in body[body.index('const/4 v7, 0x2'):].splitlines() if s.strip()]
    regs = dict(p0='owner', p1='event', v1=raw, v2=70, v4=180, v5=80, v6=190, v8='socket')
    pc = 0
    for _ in range(24):
        op, *args = code[pc].replace(',', '').split()
        pc += 1
        if op.startswith(':'):
            continue
        if op.startswith('const/'):
            regs[args[0]] = int(args[1], 0)
        elif op == 'and-int/lit16':
            regs[args[0]] = regs[args[1]] & int(args[2], 0)
        elif op in ('move', 'move-object'):
            regs[args[0]] = regs[args[1]]
        elif op.startswith('if-'):
            a, b = (regs[r] for r in args[:2])
            if {'if-eq': a == b, 'if-ne': a != b, 'if-le': a <= b}[op]:
                pc = code.index(args[2])
        elif op == 'invoke-direct/range' and '->cmMove(' in code[pc-1]:
            if '{v1 .. v8}' not in code[pc-1] or code[pc] != 'return-void':
                raise AssertionError('Wrong registers or fallthrough to original packet')
            return [regs['v' + str(i)] for i in range(1, 9)]
        elif op == 'new-instance' and args[1] == 'Lnv;':
            return 'original'
        else:
            raise AssertionError('Unexpected input path: ' + code[pc-1])
    raise AssertionError('Loop in dispatch')


class InputU011Test(unittest.TestCase):
    def test_action_keeps_both_pairs_pointer_index_and_link(self):
        for action in (0, 1, 3, 5, 6, 261, 262, 2):
            with self.subTest(action=action):
                self.assertEqual(dispatch(action), ['owner', 70, 'event', 180, 80, 190, action, 'socket'])
        for action in (4, 7, 8, 9, 10, 0x102):
            self.assertEqual(dispatch(action), 'original')

    def test_one_queue_lock_on_the_live_writer_path_and_no_stale_input(self):
        ordered(method('qb2', 'f'), 'iget-object v8, p0, Lqb2;->cmSocket:', '->getAction()',
                '->cmAdmitDown()', '->cmSkip:', '->e(FZ)', '->cmMove(')
        move = method('qb2', 'cmMove')
        ordered(move, '->cmSocket:', 'if-ne v0, p7,', '->sample(', 'monitor-enter',
                '->cmSocket:', 'if-ne v3, v0,', '->X:Ljava/lang/Thread;', '->isAlive()',
                '->Y:Ljava/util/Timer;', 'if-nez ', '->b()V', '->peekLast(', '->addLast(', 'monitor-exit')
        self.assertEqual(move.count('->b()V'), 1)
        self.assertNotIn('MotionEvent;', (ROOT/'pb2.smali').read_text())
        self.assertNotIn(':Landroid/view/MotionEvent;', (ROOT/'com/carmore/carlife/Move123.smali').read_text())
        ordered(method('qb2', 'cmReset'), 'monitor-enter', '->clear()', '->cmSocket:', 'monitor-exit')
        ordered(method('s2', 'b'), '->pollFirst()', '->cmSocket:', 'monitor-exit', '->cmPacket(', '->cmSend(')
        ordered(method('qb2', 'cmSend'), '->cmSocket:', 'if-ne ', 'Lv00;->k:', 'if-ne ', '->k(Lnv;)I')

    def test_critical_events_are_not_merge_or_trim_candidates(self):
        move = method('qb2', 'cmMove')
        branches = re.findall(r'if-ne p6, v6, (:\w+)', move)
        self.assertEqual(len(branches), 2)
        push, critical = branches
        ordered(move, 'const/4 v6, 0x2', 'if-ne p6, v6, ' + push, '->peekLast()', '->cmMove:',
                '->merge(', '\n    ' + push, 'new-instance v4, Lpb2;', '{v4, v5, p6}',
                'if-ne p6, v6, ' + critical, '->cmMove:', 'goto ', '\n    ' + critical, '->cmTouch:',
                '->addLast(', '->cmTrim(', '->notifyAll(')
        self.assertEqual(move.count('->addLast('), 1)
        self.assertNotIn('->cmTouch:', method('qb2', 'cmTrim'))
        packet = method('qb2', 'cmPacket')
        targets = re.findall(r'if-nez v0, (:\w+)', packet)
        self.assertEqual(len(targets), 2)
        self.assertEqual(targets[0], targets[1])
        ordered(packet, '->cmMove:', '->cmTouch:', '->a:Lnv;', 'return-object', '\n    ' + targets[0],
                'iget v1, p1, Lpb2;->b:I', '->x:I', '->y:I', '->px:I', '->py:I', '0x68001',
                '->setX(', '->setY(', '->setPointerx(', '->setPointery(', '{v0, v1}', '->setAction(')
        self.assertNotIn('MotionEvent;', packet)
        # Encoding and register order must match the original 116 fallback.
        def encoder(body):
            start = body.index('new-instance p1, Lnv;')
            end = body.index('Lnv;->b(I)V', start) + len('Lnv;->b(I)V')
            return body[start:end]
        self.assertEqual(encoder(packet), encoder(method('qb2', 'f')))
        reads = re.findall(r'iget (v[0-9]+), v0, Lcom/carmore/carlife/Move123;->(\w+):I', packet)
        self.assertEqual(reads, [('v2', 'x'), ('v4', 'y'), ('v5', 'px'), ('v6', 'py')])


if __name__ == '__main__':
    unittest.main()
