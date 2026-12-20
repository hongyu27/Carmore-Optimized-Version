"""Check the wired controls on the assembled and re-disassembled CarLife page."""
import re
import sys
from pathlib import Path


def clicks(body, view, mode, handled, held=False):
    """Follow the click dispatcher's integer branches to its actual connection calls."""
    lines = [s.strip() for s in body.splitlines() if s.strip() and not s.strip().startswith(('.', '#'))]
    results = {'getId()I': view, 'K()I': mode, 'cmRetryWired()Z': handled,
               'cmRetryWireless()Z': handled, 'held()Z': held}
    registers, calls = {}, []
    pc = 0
    for _ in range(len(lines)):
        op = lines[pc]
        pc += 1
        if op == 'return-void':
            return calls
        if op.startswith(':'):
            continue
        if op.startswith('invoke-'):
            target = op.split('->')[-1]
            if target == 'J(IZ)V':
                _, arg, restore = re.search(r'\{([^}]+)\}', op)[1].split(', ')
                calls.append(('select', registers[arg], registers[restore]))
            elif target == 'N()V':
                calls.append('auto')
            elif target == 'cmRetryWired()Z':
                calls.append('retry')
            elif target == 'cmRetryWireless()Z':
                calls.append('wireless')
            elif target == 'cmChoose()V':
                calls.append('consent')
            elif target == 'cmChooseTransport(I)V':
                modeArg = re.search(r'\{([^}]+)\}', op)[1]
                assert registers[modeArg] == 1, 'Only hotspot and wireless retry enter transport selection'
                calls.append('consent')
            elif target not in results and 'Lta1;->' not in op:
                raise AssertionError(op)
            result = results.get(target)
        elif op.startswith('move-result '):
            registers[op.split()[1]] = result
        elif op.startswith(('const ', 'const/4 ')):
            dest, value = op.split(' ', 1)[1].split(', ')
            registers[dest] = int(value, 0)
        elif op.startswith('if-'):
            branch, args = op.split(' ', 1)
            *args, label = args.split(', ')
            a = registers[args[0]]
            b = registers[args[1]] if len(args) == 2 else 0
            if {'if-ne': a != b, 'if-nez': a != 0, 'if-eqz': a == 0}[branch]:
                pc = lines.index(label)
        elif not op.startswith('const-string '):
            raise AssertionError(op)
    raise AssertionError('Click failed to return')


def verify(root):
    page = (root / 'ac1.smali').read_text(encoding='utf-8')
    page = re.sub(r'\\u([a-fA-F0-9]{4})', lambda m: chr(int(m[1], 16)), page)
    methods = {part.splitlines()[0].split('(')[0].split()[-1]: part.partition('\n')[2].split('.end method')[0]
               for part in page.split('.method ')[1:]}
    click = methods['onClick']
    wired, retry, hotspot = 0x7f0a00ec, 0x7f0a01a7, 0x7f0a00e9
    for button in (wired, retry):
        for held in (False, True):
            assert clicks(click, button, 0, True, held) == ['retry'], 'Wired retry must consume the click'
            assert clicks(click, button, 0, False, held) == ['retry', 'consent', ('select', 0, 0)]
    assert clicks(click, wired, 1, True) == ['consent', ('select', 0, 0)]
    if 'cmWirelessWaiting' in methods or '->cmRetryWireless()Z' in click:
        for button, mode in ((hotspot, 0), (hotspot, 1), (retry, 1)):
            for held in (False, True):
                assert clicks(click, button, mode, True, held) == ['wireless']
                assert clicks(click, button, mode, False, held) == ['wireless', 'consent', ('select', 1, 0)]
        assert '->cmRetryWireless()Z' not in page.replace(click, '')
        assert '->cmWirelessWaiting()Z' in methods['N']
        assert 'WirelessPrompt;->unbind(' in methods['q']
        assert 'WirelessPrompt;->refresh(' in methods['v']
        for method, action in (('J', 'bind'), ('cmWirelessWaiting', 'refresh')):
            body = methods[method]
            assert body.index('WirelessPrompt;->' + action + '(') < body.index('->cmListenWireless()V')
            assert '->cmChoose(' not in body
        assert methods['J'].index('->cmListenWireless()V') < methods['J'].index('Lv00;->k(')
        assert '->cmWirelessWaiting()Z' in (root / 'bd.smali').read_text(encoding='utf-8')
        assert '->cmWirelessWaiting()Z' in (root / 'CarMoreProjectionRecovery.smali').read_text(encoding='utf-8')
    else:
        # Unmodified 123 releases still route the old Wi-Fi retry button to N.
        assert clicks(click, hotspot, 0, True) == ['consent', ('select', 1, 0)]
        assert clicks(click, retry, 1, True) == ['auto']
        assert clicks(click, retry, 1, True, held=True) == ['consent', ('select', 1, 0)]
    for passive in (0x7f0a00eb, 0x7f0a01a0):
        prefix=click.split('    const v0, '+hex(passive))[1].split('    return-void')[0]
        assert '->cmChoose(' not in prefix
        assert '->cmRetryWireless(' not in prefix
    assert '->cmRetryWired()Z' not in page.replace(click, '')
    for name in ('J', 'N'):
        assert '->cmRestoreAllowed()Z' in methods[name]
    assert '"有线重连"' in methods['J'] and '"有线"' in methods['J']
    for name in ('J', 'P'):
        assert '「有线重连」' in methods[name] and '0x7f12012c' not in methods[name]
    print('Wired reconnect, fallback, hotspot selection and restore checks passed')


if __name__ == '__main__':
    verify(Path(sys.argv[1]))
