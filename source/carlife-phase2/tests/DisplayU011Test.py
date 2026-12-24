"""Exercise display worker ownership after DEX round-trip."""
import operator
from pathlib import Path
import sys
import unittest

ROOT = Path(sys.argv.pop(1))
DISPLAY = (ROOT/'k.smali').read_text()
DECODER = (ROOT/'b70.smali').read_text()
CURRENT = 'Lk;->cmCurrent()Z'


def instructions(text, name):
    method = next(m for m in text.split('.method ') if ' '+name+'(' in m.split('\n')[0])
    return [ln.strip() for ln in method.split('.end method')[0].splitlines()[1:]
            if ln.strip() and not ln.strip().startswith(('.', '#'))]


class DisplayTest(unittest.TestCase):
    def test_display_keeps_own_codec_and_info(self):
        self.assertIn('.field public final cmInfo:',DISPLAY)
        self.assertIn('.field public final cmCodec:',DISPLAY)
        run = '\n'.join(instructions(DISPLAY,'run')).split('->dequeueOutputBuffer(')[0]
        self.assertIn('Lk;->cmCodec:',run)
        self.assertIn('Lk;->cmInfo:',run)
        self.assertNotIn('Lb70;->V:',run)
        self.assertNotIn('Lb70;->V:', '\n'.join(instructions(DECODER,'o')))

    def test_only_live_worker_with_matching_generation_and_codec_can_render(self):
        code = instructions(DISPLAY, 'cmCurrent')
        for live in (0,1):
            for generation in (3,4):
                for codec in (0,20,21):
                    fields = {'d':live,'X':3,'Y':1,'M':generation,'cmCodec':20,'b':codec}
                    reg = {'p0':33}
                    i = 0
                    for _ in range(26):
                        op,_,args = code[i].partition(' ')
                        i += 1
                        x,*a = args.split(', ')
                        if op.startswith(':') or op=='check-cast': continue
                        if op.startswith('iget'):
                            reg[x] = fields[a[1].split('->')[1].split(':')[0]]
                        elif op.startswith('const'):
                            reg[x] = int(a[0],0)
                        elif op.startswith('if-'):
                            rhs = 0 if op.endswith('z') else reg[a[0]]
                            if getattr(operator,op[3:5])(reg[x],rhs):
                                i = code.index(a[-1])
                        elif op=='return':
                            self.assertEqual(reg[x],int(live and generation==3 and codec==20))
                            break
                        else: self.fail(op)
                    else: self.fail('cmCurrent did not return')

    def test_late_recovery_rechecks_under_original_monitor(self):
        code = instructions(DECODER,'s')
        start = next(i for i,l in enumerate(code) if '->e:Lk;' in l)
        self.assertLess(code.index('monitor-enter v1'),start)
        self.assertIn('Lb70;->M:I', '\n'.join(code[:start]))
        for worker, sender, current in [(0,3,1),(2,3,1),(3,3,0),(3,3,1)]:
            reg = {'v0':worker}
            calls = []
            i = start+1
            for _ in range(20):
                ln = code[i]
                i += 1
                op, _, args = ln.partition(' ')
                x,*a = args.split(', ')
                if op.startswith(':'): continue
                if '->currentThread()' in ln: result = sender
                elif CURRENT in ln: result = current
                elif op.startswith('move-result'): reg[x] = result
                elif op.startswith('if-'):
                    rhs = 0 if op.endswith('z') else reg[a[0]]
                    if getattr(operator,op[3:5])(reg[x],rhs):
                        i = code.index(a[-1])
                elif op.startswith('const'): reg[x] = int(a[0],0)
                elif '->L:I' in ln:
                    self.assertEqual(0,reg[x])
                    calls.append('clear')
                elif '->u()V' in ln: calls.append('reset')
                elif ln=='monitor-exit v1': calls.append('unlock')
                elif ln=='return-void': break
                else: self.fail(ln)
            else: self.fail('recovery did not return')
            expected = ['clear','reset'] if worker == sender and current else []
            self.assertEqual(calls,expected+['unlock'])

    def test_late_output_is_released_once_without_presentation(self):
        code = instructions(DECODER,'o')
        self.assertIn(CURRENT, code[1])
        self.assertTrue(code[0].startswith(':'))
        # Follow the stale branch after the initial and the zero-timeout dequeue.
        for index in (-2,-1,0,4):
            releases = []
            i = 3
            for _ in range(12):
                ln = code[i]
                i += 1
                if ln.startswith(':'): continue
                if ln.startswith('if-nez v0,'): continue
                if ln.startswith('if-ltz p2,'):
                    if index<0: i = code.index(ln.split(', ')[1])
                elif '->releaseOutputBuffer(' in ln:
                    self.assertIn('{p1, p2, v0}',ln)
                    releases.append(index)
                elif ln=='return-void': break
                else: self.fail(ln)
            else: self.fail('old display kept draining')
            self.assertEqual(releases,[index] if index>=0 else [])
        loop = next(i for i,l in enumerate(code) if '->dequeueOutputBuffer(' in l)
        self.assertTrue(code[loop+2].endswith(' '+code[0]))
        run = '\n'.join(instructions(DISPLAY,'run'))
        self.assertIn(CURRENT,run.split('->o(')[1].split('Lb70;->L:I')[0])
        self.assertIn(CURRENT,run.split('Lb70;->L:I')[1])
        self.assertIn(CURRENT,run.split('->sleep(J)V')[1].split('->s(I)V')[0])


if __name__ == '__main__':
    unittest.main()
