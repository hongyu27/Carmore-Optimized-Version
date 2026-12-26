"""Add bounded, wired-only startup observations to the exact P1.9 controller."""
from hashlib import sha256
from pathlib import Path

PP = 'Lcom/carmore/shaded/pp;'
SOURCE = '330e2ed83ff889835d83410d0c7eba1c27b7ff306833f5540c6c25f68f94b664'
TEMPLATE = Path(__file__).resolve().parents[1] / 'apple/Air135.smali'


def patch(source: str) -> str:
    if sha256(source.encode()).hexdigest() != SOURCE:
        raise ValueError('Air135 needs the original 134 controller disassembly')
    field = '.field private final S5:Landroid/content/Context;'
    state = '.field private volatile air135Seen:Ljava/util/concurrent/atomic/AtomicInteger;'
    text = source.replace(field, field + '\n\n' + state)

    def after(signature, anchor, code):
        nonlocal text
        start = text.index(' ' + signature + '(')
        end = text.index('.end method', start)
        if text.count(anchor, start, end) != 1:
            raise ValueError(f'Air135 cannot locate {signature} anchor')
        offset = text.index(anchor, start, end) + len(anchor)
        text = text[:offset] + '\n    ' + code + text[offset:]

    # Only runStack creates this optional state. Wireless controllers leave it null.
    after('Y5', 'iput-object v0, v1, ' + PP + '->u6:Lcom/shilapi/xcertplay/transport/Iap2UsbMuxHost;',
          'invoke-direct {v1}, ' + PP + '->air135Open()V')
    # The bridge's existing diagnostic callback and the active listener's debug
    # callback run even when verbose Android logging is disabled.
    for accessor, original, observer in [('W1', 'W3', 'Ncm'), ('X1', 'b4', 'Tcp')]:
        after(accessor, 'invoke-direct {p0, p1}, ' + PP + '->' + original + '(Ljava/lang/String;)V',
              'invoke-direct {p0, p1}, ' + PP + '->air135' + observer + '(Ljava/lang/String;)V')
    # f6 receives progress *after* the send. Preserve all watchdog operations and
    # timestamps before inspecting it. Neither the original input nor a port is logged.
    after('f6', 'invoke-direct {p1, p0}, ' + PP + '->b4(Ljava/lang/String;)V',
          'invoke-direct {p1, p2}, ' + PP + '->air135Progress(Ljava/lang/String;)V')
    # At each site p1 is the old debug string, dead immediately after b4.
    # c6 reaches this point only for the current live watchdog.
    for method, bit in [('e6', '0x80'), ('c6', '0x100')]:
        after(method, 'invoke-direct {p0, p1}, ' + PP + '->b4(Ljava/lang/String;)V',
              'const/16 p1, ' + bit + '\n    invoke-direct {p0, p1}, ' + PP + '->air135Mark(I)V')
    return text + '\n' + TEMPLATE.read_text(encoding='utf-8')


PATCHES = {'com/carmore/shaded/pp.smali': patch}


def apply(root: Path) -> None:
    for relative, transform in PATCHES.items():
        path = root / relative
        path.write_text(transform(path.read_text(encoding='utf-8')), encoding='utf-8')
