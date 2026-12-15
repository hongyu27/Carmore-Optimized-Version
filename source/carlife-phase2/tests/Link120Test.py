"""Read back the real classes after assembly. No host test stubs in the APK."""
import sys
import unittest
from pathlib import Path

root=Path(sys.argv.pop(1))
rec='CarMoreProjectionRecovery'
ns='com/carmore/carlife/'

def method(name,sig):
    blocks=(root/(name+'.smali')).read_text().split('.method ')[1:]
    return next(b.split('.end method')[0] for b in blocks if sig in b.splitlines()[0])

class Link120Test(unittest.TestCase):
    def ordered(self,body,*items):
        prev=-1
        for item in items:
            prev=body.index(item,prev+1)

    def test_live_pipe(self):
        run=method('l',' run()V')
        self.ordered(run,'->cmRead(', 'UsbPipe;->forward(', 'Lm;->c(I[B)V')
        watch=method('k',' run()V')
        self.assertEqual(2,watch.count('->cmExpired()Z'))
        self.ordered(method('k',' cmExpired()Z'),'Lo;->f:', 'Ln;->b:Lk;', 'UsbPipe;->expired(')
        self.assertIn('->cmLost(Lk;)',watch)
        self.assertIn('->attach(Ljava/lang/String;Ljava/util/Map;J)Z',
                      method('CarMoreAoaStartup',' cmAttach('))

    def test_cleanup(self):
        run=method(rec+'$Cleanup',' run()V')
        self.ordered(run,'Ln;->e()V','Lo;->f:', 'UsbPipe;->plan(', 'Ln;->h()V',
                     'Lo;->f:', 'UsbPipe;->rearm(', '->reportPresence(')
        self.assertEqual(1,run.count('UsbPipe;->rearm('))
        self.assertIn('->cmFinishHome()',method(rec+'$Cleanup',' complete()V'))
        self.ordered(method(rec,' cmEnd('),'->manual(', '->stop(I)', 'Lr00;->c()', '->disconnected(')
        self.ordered(method(rec,' cmRetryWired('),'->retryClick(', '->cmEnd(', '->cmChoose()', 'Lv00;->k(')

    def test_bounded_home(self):
        self.ordered(method('com/baidu/carlifevehicle/CarlifeActivity',' p()V'),
                     '->cmLeave()', '->cancel()', '->cmHome(')
        self.ordered(method(rec,' cmHome('),'->cleaning:', '0x708','->postDelayed(')
        self.ordered(method(rec,' run()V'),'->cmPending:', '->P1:', '->isFinishing()', 'Ld71;->f(')
        for m in (' cmRetryWired(', ' cmHome(', ' cmEnd('):
            body=method(rec,m)
            for forbidden in ('->openDevice(', '->setConfiguration(', '->sleep(', '->join('):
                self.assertNotIn(forbidden,body)

    def test_own_device_only(self):
        safe=(root/(ns+'UsbRearm.smali')).read_text()
        self.assertNotIn('Landroid/hardware/usb/UsbConfiguration;',safe)
        self.assertIn('unsupported',safe)
        impl=(root/(ns+'UsbRearm$Api21.smali')).read_text()
        self.assertEqual(1,impl.count('->setConfiguration('))
        self.ordered(impl,'->hasPermission(', '->openDevice(', '->getRawDescriptors(',
                     '->hasPermission(', '->setConfiguration(', '->close()')
        for forbidden in ('->getSerialNumber(', '->claimInterface(', '->requestPermission(',
                          '->resetDevice(', '->controlTransfer(', '->getMessage('):
            self.assertNotIn(forbidden,safe+impl)

if __name__=='__main__':
    unittest.main()
