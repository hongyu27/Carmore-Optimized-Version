"""Regression checks on the final assembled DEX, after re-disassembly."""
from pathlib import Path
import sys
import unittest

root = Path(sys.argv.pop(1))

def method(name, signature):
    text = (root / (name+'.smali')).read_text()
    return next(part.split('.end method')[0] for part in text.split('.method ') if signature in part.splitlines()[0])

class Release118Test(unittest.TestCase):
    def test_manual_exit_and_keep_navigation(self):
        act = 'com/baidu/carlifevehicle/CarlifeActivity'
        z = method(act, ' z()V')
        self.assertIn('Lnb2;', z[:z.index('->cmLeave()V')])
        self.assertNotIn('->cmLeave()V', method(act, ' onPause()V'))
        self.assertIn('->cmLeave()V', method(act, ' p()V'))
        self.assertIn('->w()V', z)
        self.assertIn('->I()V', z)
        self.assertIn('->cmRestoreAllowed()', method('ac1', ' J(IZ)V'))
        # From 121 onward J is also a settings path. Only onClick may release a stop.
        self.assertNotIn('->user()', method('ac1', ' J(IZ)V'))
        self.assertIn('->cmChoose()',method('ac1',' onClick('))
        self.assertIn('->held()', method('ac1',' onClick('))

    def test_only_one_owner_of_teardown(self):
        cleanup = method('CarMoreProjectionRecovery$Cleanup',' run()V')
        self.assertLess(cleanup.index('Ln;->e()V'), cleanup.index('Ln;->h()V'))
        self.assertLess(cleanup.index('Ln;->h()V'), cleanup.index('cleanup completed: decoder'))
        loop = method('k', ' run()V')
        self.assertIn('->cmLost(Lk;)V',loop)
        self.assertNotIn('Lo;->v()V',loop)
        self.assertIn('Ln;->b:Lk;',method('n',' cmLost('))
        self.assertIn('->canScan(J)Z',method('CarMoreAoaStartup',' canScan()Z'))
        self.assertIn('->loss(IJJ)J',method('CarMoreProjectionRecovery',' disconnected('))
        # USB must still deliver the original disconnect state 2 to the UI.
        tail = method('CarMoreProjectionRecovery',' disconnected(').split('const/4 v0, 0x2')[-1]
        self.assertIn('Lui;->b(I)V',tail)
        self.assertNotIn('move-result v0',tail.split('Lui;->b(I)V')[0])
        self.assertIn('Ljava/lang/Thread;->join(J)V',cleanup)
        self.assertLess(cleanup.index('Ln;->e()V'),cleanup.index('->join(J)V'))
        self.assertLess(cleanup.index('->join(J)V'),cleanup.index('Ln;->h()V'))

    def test_partial_connection_still_queues_teardown(self):
        guard = method('n',' cmLost(')
        self.assertIn('->canAcceptLink()Z',guard)
        self.assertIn('Lo;->f:',guard)
        self.assertIn('->willDisconnect(Z)V',guard)
        self.assertIn('0x3ea',guard)
        self.assertIn('Lui1;->a(I)V',guard)
        self.assertIn('Lr00;->h:Z',method('k',' run()V'))

    def test_plug_events_and_bound_owners(self):
        receiver = method('r00',' b(Lcom/baidu/carlifevehicle/CarlifeActivity;)V')
        for event in ('USB_DEVICE_ATTACHED','USB_DEVICE_DETACHED','USB_PERMISSION'):
            self.assertIn(event, receiver)
        self.assertIn('->cmRead(', method('l',' run()V'))
        self.assertIn('->cmWrite(', method('m',' run()V'))
        self.assertNotIn('Lr00;->c()V', method('m',' run()V'))
        self.assertIn('->detached(',method('CarMoreAoaStartup',' usbEvent('))

if __name__ == '__main__':
    unittest.main()
