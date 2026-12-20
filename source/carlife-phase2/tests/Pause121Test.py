"""Post-D8 checks on real startup, navigation and receiver dispatch."""
from pathlib import Path
import sys, unittest

root=Path(sys.argv.pop(1))
rec='CarMoreProjectionRecovery'
act='com/baidu/carlifevehicle/CarlifeActivity'
startup='CarMoreAoaStartup'
ns='com/carmore/carlife/'

def method(name,signature):
    parts=(root/(name+'.smali')).read_text().split('.method ')[1:]
    return next(p.split('.end method')[0] for p in parts if signature in p.splitlines()[0])

class Pause121(unittest.TestCase):
    def ordered(self,body,*tokens):
        pos=-1
        for token in tokens: pos=body.index(token,pos+1)

    def test_receiver_and_activity_guard(self):
        for sig in [' usbEvent(', ' activityAttach(']:
            route=method(startup,sig)
            self.ordered(route,'->priority(', '->ignored(', '->cmAllowUsbEvent(', '->cmAttach(')
        self.ordered(method(startup,' cmAllowUsbEvent('),'UsbExit;->attach(', 'Lv00;->k(')
        self.assertIn('UsbExit;->removed(',method(startup,' usbEvent('))
        self.ordered(method(act,' onCreate('),'UsbExit;->fresh(', '->onCreate(')

    def test_manual_ownership(self):
        self.ordered(method(rec,' cmEnd('),'->stop(I)', 'UsbExit;->pause(', '->cancel()')
        self.ordered(method(rec,' cmChoose('),'UsbExit;->choose(')
        self.ordered(method('ac1',' J(IZ)V'),'->cmRestoreAllowed()', '->held()Z','Lv00;->k(')
        click=method('ac1',' onClick(')
        if '->cmChooseTransport(I)' in click:
            self.assertEqual(2,click.count('->cmChooseTransport(I)'))
            self.assertEqual(2,click.count('->cmChoose()'))
        else:
            self.assertEqual(4,click.count('->cmChoose()'))
        for sig in (' J(IZ)V',' N()V',' P('):
            ui=method('ac1',sig)
            self.assertNotIn('->cmChoose()',ui)
            self.assertNotIn('->user()',ui)
        for sig in (' J(IZ)V',' P('):
            # baksmali emits Chinese text as Unicode escape sequences.
            text=method('ac1',sig)
            hint='已断开，点「有线重连」继续'
            self.assertTrue(hint in text or hint.encode('unicode_escape').decode() in text)

    def test_limited_recovery(self):
        stream=(root/(ns+'UsbPipe.smali')).read_text()
        self.assertIn('"first-header"',stream)
        self.assertEqual(1,stream.count('->allowAutoRearm()Z'))
        self.assertEqual(1,stream.count('UsbRearm;->request('))
        persist=(root/(ns+'UsbExit.smali')).read_text()
        for forbidden in ('->getSerialNumber(', '->putString(', '->openDevice(', '->requestPermission('):
            self.assertNotIn(forbidden,persist)

if __name__=='__main__':
    unittest.main()
