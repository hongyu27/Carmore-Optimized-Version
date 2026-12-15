"""Exercise the 116 USB patch against original smali, optionally including a DEX round trip."""
from pathlib import Path
import sys
import tempfile

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
FILES = {'l.smali', 'm.smali', 'o.smali', 'r00.smali'}


def method(src, sig):
    return next(m.split('.end method')[0] for m in src.split('.method ')[1:]
                if m.splitlines()[0].endswith(' ' + sig))


def ordered(src, *parts):
    for part in parts:
        index = src.find(part)
        assert index != -1, part
        src = src[index + len(part):]


def verify(root):
    reader, writer, usb, reset = ((root / (name+'.smali')).read_text()
                                  for name in ('l', 'm', 'o', 'r00'))
    for worker, field, slot in ((reader, 'Ll;->c:Z', 'Ln;->c:Ll;'),
                                (writer, 'Lm;->d:Z', 'Ln;->d:Lm;')):
        assert '.field public final cmUsb:Landroid/hardware/usb/UsbDeviceConnection;' in worker
        check = method(worker, 'cmCurrent()Z')
        for item in (field, slot, 'Lv00;->p:I', '0x2', '->cmUsb:', 'Lo;->f:', 'if-ne'):
            assert item in check
    for slot in 'defghi':
        assert 'Ln;->'+slot+':Lm;' in method(writer, 'cmCurrent()Z')
    assert 'Lo;->d(I[B)I' not in reader and reader.count('Ll;->cmRead(I[B)I') == 3
    assert 'Lr00;->e(Z)V' not in reader and 'Lr00;->c()V' not in reader
    run = method(reader, 'run()V')
    assert 'iput-boolean' not in run and run.count('Ll;->cmFail(') == 5
    ordered(run, 'Ln;->d:Lm;', 'Ll;->cmCurrent()', 'Ll;->cmUsb:', 'Lm;->cmUsb:',
            'if-ne', 'Lm;->cmCurrent()', 'Lm;->c(I[B)V')
    read = method(reader, 'cmRead(I[B)I')
    assert 'monitor-enter' not in read
    ordered(read, 'cmCurrent()', '->cmUsb:', '->cmIn:', '->transfer(', 'cmCurrent()', 'return v0')
    ordered(method(reset, 'resetIfActiveAoaReader(Ln;Ll;)V'), 'monitor-enter', 'Ll;->cmCurrent()',
            'if-eqz', 'Lr00;->c()', 'monitor-exit')
    assert 'Lr00;->c()V' not in writer and 'Lo;->f(I[B[B)I' not in writer
    run = method(writer, 'run()V')
    ordered(run, 'Lo;->cmWrite(Lm;I[B[B)I', 'usb bulk write failed', 'Lr00;->cmResetWriter(')
    ordered(method(usb, 'cmWrite(Lm;I[B[B)I'), 'monitor-enter', 'Lm;->cmCurrent()', 'if-eqz',
            'Lo;->f:', 'Lm;->cmUsb:', 'if-ne', 'Lo;->f(I[B[B)I', 'monitor-exit')
    ordered(method(reset, 'cmResetWriter(Lm;Ljava/lang/String;)V'), 'monitor-enter',
            'Lm;->cmCurrent()', 'if-eqz', 'LCarMoreDiagnostics;->event(', 'Lr00;->c()', 'monitor-exit')


def main(orig, tools=None):
    originals = {name:(orig/name).read_text() for name in FILES}
    assert originals['l.smali'].count('Lo;->d(I[B)I') == 3
    assert originals['l.smali'].count('Lr00;->e(Z)V') == 1
    assert originals['m.smali'].count('Lr00;->c()V') == 2
    assert originals['m.smali'].count('Lo;->f(I[B[B)I') == 1
    print('116 reproduced: reader takes live global transport, three unguarded reset paths')
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)/'classes'
        root.mkdir()
        for name, src in originals.items():
            (root/name).write_text(src)
        import usb_io
        assert usb_io.patch(root) == FILES
        verify(root)
        for sig in ('d(I[B)I', 'f(I[B[B)I'):
            assert method((root/'o.smali').read_text(), sig) == method(originals['o.smali'], sig)
        try:
            usb_io.patch(root)
        except ValueError:
            pass
        else:
            raise AssertionError('reapplying patch must fail')
        if tools:
            import build
            cp = build.tool_classpath(tools)
            dex = Path(tmp)/'classes.dex'
            readback = Path(tmp)/'readback'
            build.dex_tool(cp, 'a', root, dex)
            build.dex_tool(cp, 'd', dex, readback)
            verify(readback)
            print('DEX 035 round trip passed')
    print('USB I/O guard checks passed')


if __name__ == '__main__':
    main(*(Path(arg) for arg in sys.argv[1:]))
