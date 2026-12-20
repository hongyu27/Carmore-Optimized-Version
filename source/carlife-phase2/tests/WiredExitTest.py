"""Exercise confirmed-exit branches after assembling and reading back the actual DEX."""
from pathlib import Path
import re
import sys
import unittest

ROOT = Path(sys.argv.pop(1))
ACT = 'com/baidu/carlifevehicle/CarlifeActivity'
REC = 'CarMoreProjectionRecovery'


def method(owner, name):
    parts = (ROOT / (owner + '.smali')).read_text().split('.method ')[1:]
    return next(p.split('.end method')[0] for p in parts if ' '+name+'(' in p.splitlines()[0])


class WiredExitTest(unittest.TestCase):
    def run_exit(self, mode, live=False, connecting=False, page='idle', dialog=False, showing=True):
        # Stop at the actual terminal call. Do not model the destination from the input.
        state = {'p':mode, 'i':live, 'h':connecting, 'B1':True, 'X':page, 'P1':'activity',
                 'A1':True, 'cmUsbDialog':dialog, 'cmWifiDialog':dialog}
        def dispatch(owner, name):
            lines = [s.strip() for s in method(owner,name).splitlines()[1:]
                     if s.strip() and not s.strip().startswith(('#','.'))]
            r = {'p0':'activity'}
            i = 0
            for _ in range(len(lines)+1):
                line = lines[i]
                i += 1
                op, _, arg = line.partition(' ')
                if op.startswith(':'): continue
                x, *args = arg.split(', ')
                if op.startswith(('sget','iget')):
                    r[x] = state[args[-1].split('->')[1].split(':')[0]]
                elif op == 'const/4':
                    r[x] = int(args[0],0)
                elif op == 'instance-of':
                    self.assertEqual(args[1],'Lnb2;')
                    r[x] = r[args[0]] == 'touch'
                elif op.startswith('move-result'):
                    r[x] = last
                elif op.startswith('invoke-'):
                    call = arg.split('->')[1].split('(')[0]
                    if call in ('cmStopWired','cmLeave','cmStopWireless'): return call
                    if call in ('cmExitProjection','cmHasProjection'): last = dispatch(REC,call)
                    elif call == 'a': last = 'connection'
                    elif call == 'isShowing': last = showing
                    else: self.fail(line)
                elif op.startswith('if-'):
                    rhs = 0 if op.endswith('z') else r[args[0]]
                    if (r[x] == rhs) == op.startswith('if-eq'): i = lines.index(args[-1])
                elif op.startswith('goto'): i = lines.index(x)
                elif op == 'return': return r[x]
                else: self.fail(line)
            self.fail('unterminated exit path')
        return dispatch(ACT,'p')

    def test_confirm_projection_does_not_fall_through_to_home(self):
        for state in ({'live':True}, {'connecting':True}, {'page':'touch'}):
            self.assertEqual(self.run_exit(2,**state), 'cmStopWired')
            self.assertEqual(self.run_exit(5,**state), 'cmStopWireless')
        self.assertEqual(self.run_exit(2,dialog=True),'cmStopWired')
        self.assertEqual(self.run_exit(2,dialog=True,showing=False),'cmLeave')
        if '->cmWifiDialog:Z' in method(ACT,'I'):
            self.assertEqual(self.run_exit(5,dialog=True),'cmStopWireless')
            self.assertEqual(self.run_exit(5,dialog=True,showing=False),'cmLeave')
        for mode in (2,5,0):
            self.assertEqual(self.run_exit(mode), 'cmLeave')
        self.assertEqual(self.run_exit(1,live=True),'cmLeave')
        self.assertRegex(method(ACT,'p'),r'->cmStopWired\(\)V\s+return-void')
        self.assertIn('->cmUsbDialog:Z',method(ACT,'I'))
        self.assertIn('->p()V',method('qv','onClick'))

    def test_previous_session_cannot_draw_over_manual_wait(self):
        body=method(REC,'cmStopWired')
        self.assertIn('->O1:Z', body)
        for callback in ('Z0', 'Y0'):
            self.assertRegex(body, '->'+callback+r':[^\n]+\s+invoke-virtual [^\n]+->removeCallbacks\(')
        handler=method('mv','handleMessage')
        for code in ('3eb','3ec','7d4','7d5','7d6','1001b','1001c'):
            self.assertIn('0x'+code,body)
            label=re.search(r'0x'+code+r' -> (:\w+)',handler)[1]
            start=handler.split('\n    '+label+'\n')[1].lstrip()
            gate = 'manualStop' if '->cmWifiDialog:Z' in method(ACT, 'I') else 'userStopped'
            self.assertRegex(start, r'^invoke-static .*UsbCycle;->' + gate + r'\(\)Z\s+move-result v0\s+if-eqz v0, :\w+\s+return-void')
        for code in ('3ea','10021','10059'):
            self.assertNotIn('0x'+code,body)

    def test_exit_uses_existing_cleanup_without_automatic_home(self):
        body=method(REC,'cmStopWired')
        self.assertEqual(body.count('->cmLeave()'),1)
        self.assertIn('->cmResetPhoneExit()',body)
        self.assertIn('->cmPending:',body)
        for key in ('0x3eb','0x3ec','0x7d4','0x7d6'):
            self.assertIn(key,body)
        self.assertIn('->cmWiredWaiting()',body)
        self.assertIn('UsbExit;->pause(',body)
        self.assertIn('->cancel()',body)
        for token in ('->cmHome(', '->cmChoose(', '->finish(', 'Ld71;', '->postDelayed(',
                      '->startActivity(', '->cmRetryWired(', '->openDevice(', '->sleep(', '->k(I)V'):
            self.assertNotIn(token,body)
        self.assertIn('->cmStopWired()',method(ACT,'z'))
        self.assertIn('Ld71;->f(',method('u0','onClick'))
        for owner,name in ((ACT,'onPause'),(ACT,'x'),(REC,'disconnected'),('r00','c'),(REC,'cmRetryWired')):
            self.assertNotIn('->cmStopWired()',method(owner,name))
        self.assertEqual('->cmWifiDialog:Z' in method(ACT, 'I'),
                         '->cmStopWired()' in method(REC,'cmDispatchPhoneExit'))

if __name__ == '__main__':
    unittest.main()
