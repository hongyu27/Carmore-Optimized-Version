"""Release a stopped USB loopback channel even when accept or stream setup finishes late."""
from pathlib import Path

from usb118 import once


_HANDLES = (
    ('c', 'Ljava/net/ServerSocket;'),
    ('C0', 'Ljava/net/Socket;'),
    ('D0', 'Ljava/io/BufferedInputStream;'),
    ('E0', 'Ljava/io/BufferedOutputStream;'),
)

_CLOSE = """
.method private static cmClose(Ljava/io/Closeable;)V
    .locals 2
    if-eqz p0, :done
    :begin
    invoke-interface {p0}, Ljava/io/Closeable;->close()V
    :end
    .catch Ljava/lang/Exception; {:begin .. :end} :failed
    :done
    return-void
    :failed
    move-exception v0
    const-string v0, "AOAConnectManager"
    const-string v1, "USB bridge close failed"
    invoke-static {v0, v1}, Lta1;->b(Ljava/lang/String;Ljava/lang/String;)V
    return-void
.end method
"""


def patch(root: Path) -> set:
    path = root / 'm.smali'
    src = path.read_text()
    if src.count('Lr00;->cmResetWriter(') != 2 or src.count('.field public volatile d:Z') != 1:
        raise ValueError('Expected guarded USB bridge')
    # Keep the original stop flag and interrupt. A failed close must not
    # bypass the next resource. Nothing waits on accept, USB or a new lock.
    start = src.index('    :try_start_3\n', src.index('    iput-boolean v0, p0, Lm;->d:Z'))
    old = src[start:src.index('    :try_start_43\n', start)]
    if old.count('->close()V') != len(_HANDLES):
        raise ValueError('Unexpected loopback cleanup')
    stop = '    const/4 v1, 0x0\n'
    for name, kind in _HANDLES:
        field = f'{name}:{kind}'
        stop += f"""    iget-object v0, p0, Lm;->{field}
    iput-object v1, p0, Lm;->{field}
    invoke-static {{v0}}, Lm;->cmClose(Ljava/io/Closeable;)V
"""
    src = once(src, old, stop)

    # For each handle the worker publishes first, then checks volatile d.
    # If stop already passed the field, the worker closes its own local.
    # If stop follows the check it sees the publication. Overlap is safe
    # for these Closeable implementations. v11 is dead during setup.
    signature = '.method public final run()V'
    before, run = src.split(signature)
    for name, kind in _HANDLES[1:]:
        field = f'{name}:{kind}'
        before = once(before, '.field public ' + field, '.field public volatile ' + field)
        store = f'    iput-object v1, p0, Lm;->{field}'
        run = once(run, store, store + f"""
    iget-boolean v11, p0, Lm;->d:Z
    if-nez v11, :cm_live_{name}
    invoke-static {{v1}}, Lm;->cmClose(Ljava/io/Closeable;)V
    const/4 v11, 0x0
    iput-object v11, p0, Lm;->{field}
    return-void
    :cm_live_{name}""")
    path.write_text(before + signature + run + _CLOSE)
    return {path.name}
