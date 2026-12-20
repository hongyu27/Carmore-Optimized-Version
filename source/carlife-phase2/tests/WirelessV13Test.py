"""JVM regressions plus optional checks of re-disassembled V1.3 DEX."""
import os
import subprocess
import sys
import tempfile
from pathlib import Path

BASE = Path(__file__).resolve().parents[1]
TEST = BASE / 'tests'
USB = TEST / 'usb/android'


def host():
    sdk = Path(os.environ['ANDROID_HOME']) / 'platforms/android-37.0/android.jar'
    src = [BASE / 'java-v13' / (n + '.java') for n in ('UsbCycle', 'UsbExit', 'WirelessExit', 'WirelessPrompt')]
    src += [BASE / 'java/com/carmore/carlife/UsbEnumeration.java', TEST / 'WirelessExitTest.java',
            USB / 'os/SystemClock.java', USB / 'app/Activity.java', USB / 'content/Intent.java']
    src += [USB / 'hardware/usb' / (n + '.java') for n in ('UsbDevice', 'UsbConfiguration', 'UsbInterface', 'UsbEndpoint')]
    src += [TEST / 'Ducking/android/os' / (n + '.java') for n in ('Handler', 'Looper')]
    for folder in ('wifi_ui', 'wifi_v13'):
        src += sorted((TEST / folder).glob('*.java'))
    with tempfile.TemporaryDirectory() as out:
        subprocess.run(['javac', '--release', '8', '-Xlint:-options', '-encoding', 'UTF-8',
                        '-cp', sdk, '-d', out, *src], check=True)
        for test in ('WirelessExitTest', 'WirelessPromptTest', 'CarLifeStopTest'):
            subprocess.run(['java', '-cp', out + os.pathsep + str(sdk),
                            'com.carmore.carlife.' + test, 'v13'], check=True)


def readback(root):
    def method(owner, name):
        data = (root / (owner + '.smali')).read_text()
        return next(body.split('.end method')[0] for body in data.split('.method ')[1:]
                    if ' ' + name + '(' in body.splitlines()[0])

    def order(owner, name, *tokens):
        body = method(owner, name)
        for token in tokens:
            assert token in body, (owner, name, token)
            body = body.split(token, 1)[1]

    rec = 'CarMoreProjectionRecovery'
    ns = 'com/carmore/carlife/'
    order('com/unifiedconnect/app/AndroidRuntimeService', 'b',
          'WirelessExit;->restore(', 'UsbExit;->restore(', '->start(')
    order('com/baidu/carlifevehicle/connect/ConnectService', 'onCreate',
          '->stopSelf()', 'UsbExit;->restore(', '->a()V')
    order(rec, 'cmStopWired', '->P1:', 'if-nez', 'Lqn;->d:', 'UsbExit;->pause(', '->cancel()', '->cmLeave()')
    order(rec, 'cmStopWireless', 'WirelessExit;->pause(', 'UsbExit;->pauseWireless(', '->cancel(')
    order(rec, 'cmBlocked', 'WirelessExit;->held()', '->cmPhoneExitPending()', '0x2',
          'UsbExit;->blocked()', '->cmPhoneExitPending()')
    order(rec, 'cmPhoneReady', 'WirelessExit;->connected(', 'if-eqz', 'UsbExit;->wirelessReady(')
    order(rec, 'cmChooseTransport', '0x1', 'if-ne', 'UsbExit;->chooseWireless(', 'return-void', '->cmChoose()')
    order(rec + '$Cleanup', 'complete', '->access$602(', 'UsbExit;->blocked()', '->k(I)V',
          'UsbExit;->selectedWireless()', 'WirelessExit;->held()', '->cmListenWireless()')
    order('v00', 'k', 'UsbExit;->blocked()', 'return-void', 'WirelessExit;->switchAway()', '->deferModeSwitch(')
    order('r00', 'projectionReady', '0x6', '0x2', '->cmBlocked(I)', '0x5', '->cmBlocked(I)',
          'WirelessExit;->mayFinish()', 'Lr00;->c()', 'Lr00;->e(Z)')
    assert method('mv', 'handleMessage').count('UsbCycle;->manualStop()') == 7
    order('r60', 'run', 'WirelessExit;->typed(', '->cmChooseTransport(I)', '->deferModeSwitch(')
    order(ns + 'UsbExit', 'pause', '->save(', 'WirelessExit;->stopAfterUsb(')
    order(ns + 'UsbExit', 'attach', '->restore(', '->blocked()')
    assert '->user()' not in method(ns + 'UsbCycle', 'attach')
    order(ns + 'WirelessPrompt', 'update', '->quietId()', '->secondaryAction(')
    for name in ('dismiss', 'resumeRequests'):
        body = method(ns + 'WirelessExit', name)
        assert all(token not in body for token in ('->claim(', '->dispatch(', '->press(', '->typed('))
    print('V1.3 manual transport ownership verified in DEX')


if __name__ == '__main__':
    host()
    if len(sys.argv) > 1:
        readback(Path(sys.argv[1]))
