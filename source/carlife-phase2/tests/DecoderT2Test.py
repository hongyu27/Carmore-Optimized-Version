"""Exercise the T2 decoder's actual DEX branches with scripted MediaCodec returns."""
import operator
from pathlib import Path
import sys
import unittest

ROOT = Path(sys.argv.pop(1))
U011 = '--u011' in sys.argv
if U011:
    sys.argv.remove('--u011')
SLICE = 25000 if U011 else 100000
DEC = (ROOT / 'b70.smali').read_text()
WORKER = (ROOT / 'a70.smali').read_text()
OWNER = 'Lb70;->d:La70;'
DETACH = 'Lb70;->cmDetachProducer(La70;)La70;'


def body(name, text=DEC):
    return next(m.partition('.end method')[0] for m in text.split('.method ')[1:]
                if ' ' + name + '(' in m.splitlines()[0])


def code(name, text=DEC):
    return [line.strip() for line in body(name, text).splitlines()[1:]
            if line.strip() and not line.strip().startswith(('.', '#'))]


class DecoderT2Test(unittest.TestCase):
    def wait(self, budget, reset, *, ready=0, cancel='', output=-1):
        # Start after getInputBuffers. Stop at selection, the original frame failure
        # counter, or the early return. Execute jumps as encoded, including old loops.
        lines = code('l')
        i = next(i for i, ln in enumerate(lines) if '->getInputBuffers()' in ln)+2
        state = {'D':budget, 'g':reset, 'b':100, 'd':1, 'c':1, 'cmPausing':0, 'P':0, 'cmOutput':0, 'U':8}
        r = {'v2':0, 'v3':1}
        calls = spent = drains = 0
        for _ in range(2000):
            ln = lines[i]
            i += 1
            op, _, arg = ln.partition(' ')
            x, *a = arg.split(', ')
            if op.startswith(':') or op == 'const-string':
                continue
            if op == 'return-void':
                return 'cancelled', spent, drains
            if '->G:I' in ln:
                return 'timeout', spent, drains
            if op == 'aget-object':
                self.assertEqual(r[a[1]], 7)
                self.assertFalse(state['g'])
                return 'acquired', spent, drains
            if op.startswith('const'):
                r[x] = int(a[0],0)
            elif op.startswith('iget'):
                r[x] = state[a[1].split('->')[1].split(':')[0]]
            elif op.startswith('iput'):
                state[a[1].split('->')[1].split(':')[0]] = r[x]
            elif op.startswith('move-result'):
                r[x] = result
            elif op in ('move','move-object','long-to-int'):
                r[x] = r[a[0]]
            elif op == 'sub-int/2addr':
                r[x] -= r[a[0]]
            elif op == 'shr-int/lit8':
                r[x] = r[a[0]] >> int(a[1],0)
            elif op.startswith('invoke-'):
                if '->dequeueInputBuffer(' in ln:
                    calls += 1
                    spent += r[arg.split(', ')[1]]
                    self.assertLessEqual(spent,budget,'retry exceeded the original frame budget')
                    result = 7 if calls == ready else -1
                    if cancel:
                        state.update({'stop':{'c':0}, 'clear':{'d':0}, 'replace':{'d':9},
                                      'init':{'P':1}, 'pause':{'cmPausing':1}}[cancel])
                elif '->currentThread(' in ln:
                    result = 1
                elif '->dequeueOutputBuffer(' in ln:
                    self.assertEqual(0,r['v6'])
                    drains += 1
                    result = output
                elif '->sleep(' not in ln and 'Lta1;->b(' not in ln:
                    self.fail(ln)
            elif op.startswith('if-'):
                rhs = 0 if op.endswith('z') else r[a[0]]
                if getattr(operator,op[3:5])(r[x], rhs):
                    i = lines.index(a[-1])
            elif op.startswith('goto'):
                i = lines.index(x)
            else:
                self.fail(ln)
        self.fail('decoder did not return')

    def test_normal_and_reset_share_one_input_budget(self):
        for budget in (600000,1000000):
            for reset in (True,False):
                self.assertEqual(('timeout',budget,int(reset)),self.wait(budget,reset))
                self.assertEqual(('acquired',SLICE,0),self.wait(budget,reset,ready=1))
                for attempt in range(2,budget//SLICE+1):
                    result = self.wait(budget,reset,ready=attempt)
                    self.assertEqual(('acquired',attempt*SLICE),result[:2])
                    self.assertLessEqual(result[2],int(reset))

    def test_cancel_on_worker_or_session_change_without_reset(self):
        for cause in ('clear','stop','replace','init'):
            for reset in (True,False):
                self.assertEqual(('cancelled',SLICE,0),self.wait(1000000,reset,cancel=cause))

    if U011:
        def test_pause_cancels_blocked_input_only_on_a_miss(self):
            for reset in (False, True):
                self.assertEqual(('cancelled',25000,0), self.wait(600000,reset,cancel='pause'))
                self.assertEqual(('acquired',25000,0), self.wait(600000,reset,cancel='pause',ready=1))
            request = body('p')
            self.assertIn('.field public volatile cmPausing:Z',WORKER)
            self.assertLess(request.index('La70;->cmPausing:Z'),request.index('monitor-enter'))
            self.assertLess(request.index('monitor-enter'),request.rindex('La70;->cmPausing:Z'))
            self.assertLess(request.rindex('La70;->cmPausing:Z'),request.index('La70;->b()'))

    def test_alternate_format_and_original_release_still_work(self):
        self.assertEqual(('acquired',600000,1),self.wait(600000,True,ready=600000//SLICE,output=-2))
        frames = body('l')
        self.assertEqual(frames.count('->queueInputBuffer('),2)
        self.assertEqual(frames.count('->releaseOutputBuffer('),1)
        self.assertIn('DecodedOutput;->changed(',frames)
        self.assertNotIn('hasReset && inputBufferIndex',frames)
        self.assertIn('const/16 p2, 0xa',frames)
        self.assertIn('Lb70;->t()V',frames)

    def test_frame_pause_resume_use_one_checked_reference(self):
        for name in ('l','p','w'):
            lines = code(name)
            if name == 'l':
                lines = lines[lines.index('iget-boolean v0, v0, La70;->d:Z')-2:]
                self.assertTrue(lines[0].endswith(OWNER))
                self.assertTrue(lines[1].startswith('if-eqz v0,'))
            else:
                self.assertEqual(1, lines.count('iget-object v0, p0, '+OWNER))
                self.assertTrue(any(ln.startswith('if-ne v0,') for ln in lines))
                self.assertNotIn('->start()V',body(name))

    def test_only_the_owner_can_clear_a_worker(self):
        worker = body('run',WORKER)
        self.assertNotIn('iput-object v2, v0, '+OWNER, worker)
        self.assertEqual(worker.count(DETACH),2)
        self.assertEqual(DEC.count('iput-object v0, p0, '+OWNER),1)
        close = code('cmDetachProducer')
        for active,request,expected in ((1,1,1),(1,0,1),(2,1,0),(0,1,0),(0,0,0)):
            registered = active
            r = {'p1':request}
            i = locks = 0
            for _ in range(25):
                ln = close[i]
                i += 1
                op, _, arg = ln.partition(' ')
                x,*a=arg.split(', ')
                if op.startswith(':'): continue
                if op == 'monitor-enter': locks += 1
                elif op == 'monitor-exit': locks -= 1
                elif op == 'iget-object':
                    self.assertEqual(locks,1)
                    r[x] = registered
                elif op == 'if-eqz':
                    if not r[x]: i=close.index(a[-1])
                elif op == 'if-ne':
                    if r[x] != r[a[0]]: i=close.index(a[-1])
                elif op.startswith('goto'): i=close.index(x)
                elif op == 'const/4': r[x]=int(a[0],0)
                elif op == 'iput-object':
                    self.assertEqual(locks,1)
                    registered = r[x]
                elif op == 'return-object':
                    self.assertEqual((r[x],registered,locks),(expected,0 if expected else active,0))
                    break
                else: self.fail(ln)
            else: self.fail('worker detach did not return')

    def test_no_join_or_decoder_shutdown_in_publication_monitor(self):
        self.assertIn(DETACH,body('e'))
        for name in ('cmDetachProducer','z'):
            text = body(name)
            self.assertIn('monitor-enter p0',text)
            self.assertEqual(2,text.count('monitor-exit p0'))
            for item in ('->H:', '->join(', '->B()', '->stop('):
                self.assertNotIn(item,text)
        z = body('z')
        self.assertLess(z.index('monitor-enter'),z.index('new-instance'))
        self.assertLess(z.index('->start()'),z.index('monitor-exit'))
        e = body('e')
        self.assertLess(e.index(DETACH),e.index('->join('))
        end = body('run',WORKER).split('producer(exiting)=')[-1]
        self.assertLess(end.index('monitor-enter'),end.index(DETACH))
        self.assertLess(end.index(DETACH),end.index('->B()'))


if __name__ == '__main__':
    unittest.main()
