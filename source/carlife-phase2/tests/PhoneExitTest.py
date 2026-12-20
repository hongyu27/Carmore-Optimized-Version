"""Check command ownership and follow the exit branches in the final DEX."""
from pathlib import Path
import re
import sys
import unittest


ROOT = Path(sys.argv.pop(1))
REC = 'CarMoreProjectionRecovery'


def method(owner, name):
    blocks = (ROOT / (owner + '.smali')).read_text().split('.method ')[1:]
    return next(b.split('.end method')[0] for b in blocks if ' ' + name + '(' in b.splitlines()[0])


class Packet:
    """Identity of a complete MD_EXIT frame as carried by Message.obj."""


class PhoneExitTest(unittest.TestCase):
    def setUp(self):
        self.slot = 0
        self.mode = 5
        self.calls = []
        self.main_queue = []

    def drain(self):
        while self.main_queue:
            self.execute('run', self.main_queue.pop(0), owner='nv')

    def execute(self, name, *args, owner=REC):
        # Follow just the gate methods. Use a single object slot in place of
        # AtomicReference and collect the two main-thread terminal calls.
        code = [line.strip() for line in method(owner, name).splitlines()[1:]
                if line.strip() and not line.strip().startswith(('.', '#'))]
        reg = {'p' + str(i): x for i, x in enumerate(args)}
        pc = 0
        for _ in range(len(code) + 1):
            line = code[pc]
            pc += 1
            if line.startswith(':'):
                continue
            op, _, rest = line.partition(' ')
            x, *tail = rest.split(', ')
            if op == 'return-void':
                return
            if op == 'return':
                return reg[x]
            if op == 'const/4':
                reg[x] = int(tail[0], 0)
            elif op == 'const-string':
                reg[x] = tail[0]
            elif op == 'instance-of':
                self.assertEqual(tail[1], 'Lnv;')
                reg[x] = isinstance(reg[tail[0]], Packet)
            elif op == 'new-instance':
                self.assertEqual(tail[0], 'Landroid/os/Handler;')
                reg[x] = {}
            elif op.startswith('sget'):
                reg[x] = {'cmPhoneMode:I': getattr(self, 'owner_mode', 0),
                          'p:I': self.mode, 'cmPhoneExit:Ljava/util/concurrent/atomic/AtomicReference;': self
                          }[tail[0].split('->')[1]]
            elif op == 'sput':
                self.assertTrue(tail[0].endswith('->cmPhoneMode:I'))
                self.owner_mode = reg[x]
            elif op.startswith('invoke-'):
                call = rest.split('->')[1].split('(')[0]
                argv = [reg[r] for r in re.findall(r'\b[vp]\d+\b', rest.split('}')[0])]
                if call == 'get':
                    result = self.slot
                elif call == 'set':
                    self.slot = argv[1]
                elif call == 'compareAndSet':
                    result = self.slot is argv[1]
                    if result:
                        self.slot = argv[2]
                elif call == 'getMainLooper':
                    result = 'main'
                elif call == '<init>':
                    self.assertEqual(argv, [{}, 'main'])
                    argv[0]['looper'] = argv[1]
                elif call == 'post':
                    self.assertEqual(argv[0]['looper'], 'main')
                    self.main_queue.append(argv[1])
                elif call in ('cmResetPhoneExit', 'cmDispatchPhoneExit'):
                    self.execute(call, *argv)
                elif call in ('cmStopWireless', 'cmStopWired', 'phoneExited'):
                    self.calls.append(call)
                else:
                    self.assertEqual(call, 'event')
            elif op.startswith('move-result'):
                reg[x] = result
            elif op.startswith('goto'):
                pc = code.index(x)
            elif op.startswith('if-'):
                if {'if-eqz': not reg[x], 'if-ne': reg[x] != reg.get(tail[0]),
                    'if-eq': reg[x] == reg.get(tail[0])}[op]:
                    pc = code.index(tail[-1])
            else:
                self.fail(line)
        self.fail('gate failed to return')

    def test_reader_only_tags_full_exit_packet_before_post(self):
        def ordered(body, *parts):
            for part in parts:
                self.assertIn(part, body)
                body = body.split(part, 1)[1]
        ordered(method('wk2', 'g'), '->registerIfCurrent(', '"Cmd"', '->cmPhoneAttempt:', '->start()')
        ordered(method('x00', 'run'), 'Lwk2;->e()Lnv;', 'if-eqz', 'Lnv;->c:I', '0x10059',
                'if-ne', '->cmPhoneAttempt:', '->cmMarkPhoneExit(', 'if-eqz', 'Lui1;->b(')
        ordered(method('mv', 'handleMessage'), 'Message;->obj:', '->cmDispatchPhoneExit(')
        for owner, name in (('wk2', 'e'), ('wk2', 'f'), ('r00', 'c'), (REC, 'disconnected')):
            body = method(owner, name)
            self.assertNotIn('->cmMarkPhoneExit(', body)
            self.assertNotIn('->cmStopWireless(', body)

    def test_activity_destroyed_without_mv_delivery(self):
        self.assertIn('.implements Ljava/lang/Runnable;', (ROOT / 'nv.smali').read_text())
        owner, msg = object(), Packet()
        self.execute('cmOwnPhoneExit', owner)
        self.assertTrue(self.execute('cmMarkPhoneExit', owner, msg))
        self.assertFalse(self.execute('cmMarkPhoneExit', owner, Packet()))
        self.assertEqual(self.main_queue, [msg])
        self.assertEqual(self.calls, [])
        # onDestroy may remove the Activity's handler messages before mv runs.
        self.drain()
        self.assertFalse(self.execute('cmPhoneExitPending'))
        self.execute('cmDispatchPhoneExit', msg)
        self.assertEqual(self.calls, ['cmStopWireless'])

    def test_exit_then_eof_is_processed_once(self):
        publish = method('v00', 'cmPublishAttempt')
        self.assertRegex(publish, r'if-eqz p1, (:\w+)\s+invoke-static \{p1\}, '
                                 r'LCarMoreProjectionRecovery;->cmOwnPhoneExit\([^\n]+\n\s*\1\b')
        owner, msg = object(), Packet()
        self.execute('cmOwnPhoneExit', owner)
        self.assertFalse(self.execute('cmPhoneExitPending'))
        self.assertTrue(self.execute('cmMarkPhoneExit', owner, msg))
        self.assertTrue(self.execute('cmPhoneExitPending'))
        self.assertFalse(self.execute('cmMarkPhoneExit', owner, Packet()))
        # Publishing null on EOF skips cmOwnPhoneExit. A late UI message
        # remains valid for this attempt only, even with the sockets gone.
        self.execute('cmDispatchPhoneExit', Packet())
        self.assertEqual(self.calls, [])
        self.execute('cmDispatchPhoneExit', msg)
        self.drain()
        self.assertEqual(self.calls, ['cmStopWireless'])
        self.assertFalse(self.execute('cmPhoneExitPending'))

    def test_user_click_and_replacement_reject_stale_worker_and_message(self):
        old, new, msg = object(), object(), Packet()
        self.execute('cmOwnPhoneExit', old)
        self.assertTrue(self.execute('cmMarkPhoneExit', old, msg))
        self.execute('cmResetPhoneExit')
        self.assertFalse(self.execute('cmPhoneExitPending'))
        self.execute('cmDispatchPhoneExit', msg)
        self.assertFalse(self.execute('cmMarkPhoneExit', old, Packet()))
        self.execute('cmOwnPhoneExit', new)
        self.assertFalse(self.execute('cmMarkPhoneExit', old, Packet()))
        valid = Packet()
        self.assertTrue(self.execute('cmMarkPhoneExit', new, valid))
        self.execute('cmDispatchPhoneExit', msg)
        self.assertTrue(self.execute('cmPhoneExitPending'))
        self.execute('cmOwnPhoneExit', object())
        self.execute('cmDispatchPhoneExit', valid)
        self.drain()
        self.assertEqual(self.calls, [])

    def test_mode_switch_and_original_usb_exit(self):
        old, msg = object(), Packet()
        self.execute('cmOwnPhoneExit', old)
        self.assertTrue(self.execute('cmMarkPhoneExit', old, msg))
        self.mode = 2
        self.assertFalse(self.execute('cmPhoneExitPending'))
        self.execute('cmDispatchPhoneExit', msg)
        self.drain()
        self.assertEqual(self.calls, [])
        usb, valid = object(), Packet()
        self.execute('cmOwnPhoneExit', usb)
        self.assertTrue(self.execute('cmMarkPhoneExit', usb, valid))
        if '->cmChooseTransport(' in method('ac1', 'onClick'):
            self.assertTrue(self.execute('cmPhoneExitPending'))
            self.assertEqual(self.main_queue, [valid])
            self.drain()
            self.execute('cmDispatchPhoneExit', valid)
            self.assertFalse(self.execute('cmPhoneExitPending'))
            self.assertEqual(self.calls, ['cmStopWired'])
            return
        self.assertFalse(self.execute('cmPhoneExitPending'))
        self.assertEqual(self.main_queue, [])
        self.execute('cmDispatchPhoneExit', valid)
        self.assertEqual(self.calls, ['phoneExited'])


if __name__ == '__main__':
    unittest.main()
