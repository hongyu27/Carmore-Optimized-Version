"""Check the assembled 119 call sites, independently of the generator."""
import sys
from pathlib import Path
import unittest

root=Path(sys.argv.pop(1))
pipe='Lcom/carmore/carlife/UsbPipe;->'

def method(name, sig):
    src=(root/(name+'.smali')).read_text()
    return next(b.split('.end method')[0] for b in src.split('.method ') if sig in b.splitlines()[0])

class Usb119Test(unittest.TestCase):
    def test_identity(self):
        bind=method('CarMoreAoaStartup',' publishAccessory(')
        self.assertIn(pipe+'begin(',bind)
        self.assertLess(bind.index(pipe+'begin('),bind.index('iput-object p5, p0, Lo;->f:'))
        end=method('CarMoreAoaStartup',' closeIfCurrent(')
        self.assertIn(pipe+'end(',end)
        self.assertLess(end.index(pipe+'end('),end.index('iput-object v2, p0, Lo;->f:'))
        self.assertIn('->canAcceptLink()Z',method('CarMoreAoaTransport',' active()Z'))

    def test_reader(self):
        r=method('l',' cmRead(')
        self.assertIn('Ll;->X:[B',r)
        self.assertIn(pipe+'header(',r)
        self.assertIn(pipe+'body(',r)
        self.assertIn('->cmFail(',r)
        self.assertNotIn('->transfer(',r)
        self.assertEqual(2,r.count('->cmCurrent()Z'))

    def test_preserve_permissions(self):
        worker=method('CarMoreProjectionRecovery$Cleanup',' run()V')
        self.assertLess(worker.index('Ln;->h()V'),worker.index('->reportPresence('))
        probe=method('CarMoreAoaTransport',' reportPresence(')
        self.assertIn('->hasPermission(',probe)
        self.assertNotIn('->requestPermission(',probe)
        self.assertNotIn('->openDevice(',probe)
        self.assertNotIn('->getSerialNumber(',probe)
        self.assertNotIn('->append(',probe)

    def test_writer(self):
        w=method('o',' f(I[B[B)I')
        self.assertIn(pipe+'write(',w)
        self.assertLess(w.index('monitor-enter'),w.index(pipe+'write('))
        self.assertLess(w.index(pipe+'write('),w.index('monitor-exit'))
        self.assertNotIn('->transfer(',w)
        self.assertIn('->cmCurrent()',method('o',' cmWrite('))

    def test_no_raw_payload_logging(self):
        event=method('CarMoreAoaTransport',' event(')
        self.assertIn('LCarMoreDiagnostics;->event(',event)
        self.assertNotIn('Log;->',event)
        stream=(root/'com/carmore/carlife/UsbPipe.smali').read_text()
        for raw in ['->getDeviceName(', '->getSerialNumber(', '->getMessage()', '->printStackTrace(']:
            self.assertNotIn(raw,stream)
        self.assertIn('->bulkTransfer(',stream)
        self.assertIn('->receivedPacket()V',stream)

if __name__=='__main__':
    unittest.main()
