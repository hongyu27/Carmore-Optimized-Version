"""Bind each 116 AOA worker to the USB connection that created it."""
from pathlib import Path

USB = 'Landroid/hardware/usb/UsbDeviceConnection;'
EP = 'Landroid/hardware/usb/UsbEndpoint;'
INIT = '    invoke-direct {p0}, Ljava/lang/Thread;-><init>()V'


def _once(src, old, new):
    if src.count(old) != 1:
        raise ValueError('116 USB anchor changed: ' + old[:100])
    return src.replace(old, new)


def _current(reader):
    worker, active = ('Ll;', 'c') if reader else ('Lm;', 'd')
    owner = """    iget-object v0, p0, Ll;->C0:Ln;
    if-eqz v0, :stale
    iget-object v0, v0, Ln;->c:Ll;
    if-ne v0, p0, :stale""" if reader else """    sget-object v0, Ln;->j:Ln;
    if-eqz v0, :stale
""" + ''.join(f"""    iget-object v1, v0, Ln;->{slot}:Lm;
    if-eq v1, p0, :live
""" for slot in 'defghi') + '    goto :stale'
    return f"""
.method public final cmCurrent()Z
    .locals 2
    iget-boolean v0, p0, {worker}->{active}:Z
    if-eqz v0, :stale
    sget v0, Lv00;->p:I
    const/4 v1, 0x2
    if-ne v0, v1, :stale
    iget-object v1, p0, {worker}->cmUsb:{USB}
    if-eqz v1, :stale
    invoke-static {{}}, Lo;->j()Lo;
    move-result-object v0
    iget-object v0, v0, Lo;->f:{USB}
    if-ne v0, v1, :stale
{owner}
    :live
    const/4 v0, 0x1
    return v0
    :stale
    const/4 v0, 0x0
    return v0
.end method
"""


def _reader(src):
    src = _once(src, '.field public c:Z', f""".field public volatile c:Z
.field public final cmUsb:{USB}
.field public final cmIn:{EP}""")
    # Capture a consistent endpoint and connection under the publish/close lock.
    src = _once(src, INIT, INIT + f"""
    invoke-static {{}}, Lo;->j()Lo;
    move-result-object v0
    monitor-enter v0
    :cm_bind
    iget-object p1, v0, Lo;->f:{USB}
    iput-object p1, p0, Ll;->cmUsb:{USB}
    iget-object p1, v0, Lo;->g:{EP}
    iput-object p1, p0, Ll;->cmIn:{EP}
    monitor-exit v0
    :cm_end
    .catchall {{:cm_bind .. :cm_end}} :cm_fail
    goto :cm_ok
    :cm_fail
    move-exception p1
    monitor-exit v0
    throw p1
    :cm_ok""")
    # A reader cancelled after start() but before run() must stay cancelled.
    src = _once(src, 'const/4 p1, 0x0', 'const/4 p1, 0x1')
    src = _once(src, '    iput-boolean v1, p0, Ll;->c:Z', '')
    for reg in ('v3', 'v8'):
        src = _once(src, f'    iget-boolean {reg}, p0, Ll;->c:Z',
                    f'    invoke-virtual {{p0}}, Ll;->cmCurrent()Z\n    move-result {reg}')
    for line, reg, args in ((105, 'v3', 'v7, v6'), (36, 'v8', 'v9, v0'), (244, 'v4', 'v8, v5')):
        fetch = ('    invoke-static {}, Lo;->j()Lo;\n\n'
                 + ''.join(f'    .line {i}\n' for i in range(line, line+3))
                 + f'    move-result-object {reg}')
        src = _once(src, fetch, '')
        src = _once(src, f'invoke-virtual {{{reg}, {args}}}, Lo;->d(I[B)I',
                    f'invoke-virtual {{p0, {args}}}, Ll;->cmRead(I[B)I')
    dispatch = '    :goto_128\n    if-eqz v4, :cond_131'
    src = _once(src, dispatch, dispatch + f"""
    invoke-virtual {{p0}}, Ll;->cmCurrent()Z
    move-result v5
    if-eqz v5, :cond_141
    iget-object v5, p0, Ll;->cmUsb:{USB}
    iget-object v8, v4, Lm;->cmUsb:{USB}
    if-ne v5, v8, :cond_141
    invoke-virtual {{v4}}, Lm;->cmCurrent()Z
    move-result v5
    if-eqz v5, :cond_131""")

    def fail(why):
        return f'    const-string v0, "usb {why}"\n    invoke-virtual {{p0, v0}}, Ll;->cmFail(Ljava/lang/String;)V'

    old = '    invoke-virtual {p0}, Ll;->b()V'
    if src.count(old) != 3:
        raise ValueError('116 USB read exits changed')
    for why in ('read warmup timeout', 'read header lost', 'read payload failed'):
        src = src.replace(old, fail(why), 1)
    src = _once(src, """    invoke-static {}, Lr00;->a()Lr00;

    .line 316
    .line 317
    .line 318
    move-result-object v0

    .line 319
    invoke-virtual {v0, v2}, Lr00;->e(Z)V""", fail('malformed header'))
    src = _once(src, '    invoke-virtual {v0}, Ljava/lang/Throwable;->printStackTrace()V',
                fail('read exception'))
    # Reads may block, so use captured references without blocking close or writes.
    return src + _current(True) + f"""
.method public final cmRead(I[B)I
    .locals 2
    invoke-virtual {{p0}}, Ll;->cmCurrent()Z
    move-result v0
    if-eqz v0, :stale
    iget-object v0, p0, Ll;->cmUsb:{USB}
    iget-object v1, p0, Ll;->cmIn:{EP}
    if-eqz v1, :stale
    invoke-static {{v0, v1, p2, p1}}, LCarMoreAoaTransport;->transfer({USB}{EP}[BI)I
    move-result v0
    invoke-virtual {{p0}}, Ll;->cmCurrent()Z
    move-result v1
    if-eqz v1, :stale
    return v0
    :stale
    const/4 v0, -0x1
    return v0
.end method

.method public final cmFail(Ljava/lang/String;)V
    .locals 1
    invoke-virtual {{p0}}, Ll;->cmCurrent()Z
    move-result v0
    if-eqz v0, :done
    invoke-static {{p1}}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    invoke-virtual {{p0}}, Ll;->b()V
    :done
    return-void
.end method
"""


def _writer(src):
    field = '.field public volatile d:Z'
    src = _once(src, field, field + f'\n.field public final cmUsb:{USB}')
    src = _once(src, INIT, INIT + f"""
    invoke-static {{}}, Lo;->j()Lo;
    move-result-object v2
    iget-object v2, v2, Lo;->f:{USB}
    iput-object v2, p0, Lm;->cmUsb:{USB}""")
    src = _once(src, 'invoke-virtual {v6, v9, v7, v8}, Lo;->f(I[B[B)I',
                'invoke-virtual {v6, p0, v9, v7, v8}, Lo;->cmWrite(Lm;I[B[B)I')
    # v11 is dead on these exits. No exception text, phone IDs or payloads in diagnostics.
    for jump, reasons in (('goto/16', ['channel header closed', 'channel header closed']),
                          ('goto', ['channel payload closed', 'bulk write failed'])):
        old = f'    {jump} :goto_18f'
        if src.count(old) != len(reasons):
            raise ValueError('116 USB write exits changed')
        parts = src.split(old)
        src = parts[0] + ''.join(f'    const-string v11, "usb {why}"\n    goto/16 :goto_18f' + part
                                 for why, part in zip(reasons, parts[1:]))
    src = _once(src, '    :try_end_18f\n', '    const-string v11, "usb invalid channel length"\n    :try_end_18f\n')
    src = _once(src, '    invoke-virtual {v1}, Ljava/lang/Throwable;->printStackTrace()V',
                '    const-string v11, "usb channel exception"')
    old = '    invoke-virtual {v0}, Lr00;->c()V'
    if src.count(old) != 2:
        raise ValueError('116 USB writer reset changed')
    return src.replace(old, '    invoke-virtual {v0, p0, v11}, Lr00;->cmResetWriter(Lm;Ljava/lang/String;)V') + _current(False)


def _usb(src):
    if ' cmWrite(' in src or 'declared-synchronized f(I[B[B)I' not in src:
        raise ValueError('116 USB transport changed')
    # Check identity under the same monitor as the original two-part transfer.
    # Never call the reset manager while holding this lock.
    return src + f"""
.method public final declared-synchronized cmWrite(Lm;I[B[B)I
    .locals 2
    monitor-enter p0
    :start
    if-eqz p1, :stale
    invoke-virtual {{p1}}, Lm;->cmCurrent()Z
    move-result v0
    if-eqz v0, :stale
    iget-object v0, p0, Lo;->f:{USB}
    iget-object v1, p1, Lm;->cmUsb:{USB}
    if-ne v0, v1, :stale
    invoke-virtual {{p0, p2, p3, p4}}, Lo;->f(I[B[B)I
    move-result v0
    goto :finish
    :stale
    const/4 v0, -0x1
    :finish
    monitor-exit p0
    :end
    .catchall {{:start .. :end}} :error
    return v0
    :error
    move-exception v0
    monitor-exit p0
    throw v0
.end method
"""


def _reset(src):
    anchor = """resetIfActiveAoaReader(Ln;Ll;)V
    .registers 5

    monitor-enter p0

    :try_start_1"""
    src = _once(src, anchor, anchor + """
    if-eqz p2, :cond_27
    invoke-virtual {p2}, Ll;->cmCurrent()Z
    move-result v0
    if-eqz v0, :cond_27""")
    return src + """
.method public final declared-synchronized cmResetWriter(Lm;Ljava/lang/String;)V
    .locals 1
    monitor-enter p0
    :start
    if-eqz p1, :done
    invoke-virtual {p1}, Lm;->cmCurrent()Z
    move-result v0
    if-eqz v0, :done
    iget-boolean v0, p0, Lr00;->h:Z
    if-nez v0, :active
    iget-boolean v0, p0, Lr00;->i:Z
    if-eqz v0, :done
    :active
    invoke-static {p2}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    invoke-virtual {p0}, Lr00;->c()V
    :done
    monitor-exit p0
    :end
    .catchall {:start .. :end} :error
    return-void
    :error
    move-exception v0
    monitor-exit p0
    throw v0
.end method
"""


def patch(root):
    root = Path(root)
    changes = {name: fn((root/name).read_text()) for name, fn in
               [('l.smali', _reader), ('m.smali', _writer), ('o.smali', _usb), ('r00.smali', _reset)]}
    for name, src in changes.items():
        (root/name).write_text(src)
    return set(changes)
