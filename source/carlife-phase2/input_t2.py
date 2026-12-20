"""D5 development only. Leave the wire format and original write lock intact."""
from pathlib import Path
from usb118 import ACT, once
from wireless import edit

TRACE = 'Lcom/carmore/carlife/TouchTiming;'


def no_event_log(m):
    # Drop the unused MotionEvent.toString call, keep v1 for later messages.
    start = m.index('    invoke-virtual {p1}, Landroid/view/MotionEvent;->toString()')
    end = m.index('    invoke-static {v1, v0}, Lta1;->a(')
    call = m.index('\n', end)
    assert 'const-string v1, "CarlifeActivity"' in m[start:end] and 'move-result-object v0' in m[start:end]
    return m[:start] + '    const-string v1, "CarlifeActivity"' + m[call:]


def no_coordinates(m):
    # Non-MOVE input used to format all coordinates even when logging was off.
    m = once(m, '    const-string v0, "sendActionEvent: action=0x"', '')
    start = m.index('    const-string v7, "TouchListenerManager"')
    end = m.index('    new-instance p1, Lnv;', start)
    assert '->toHexString(' in m[start:end] and 'Lta1;->a(' in m[start:end]
    assert not any(line.lstrip().startswith((':','goto','if-','.catch')) for line in m[start:end].splitlines())
    return m[:start] + m[end:]


def route(m):
    m = once(m, '.locals 11', '.locals 12')
    m = once(m, '    invoke-virtual/range {v0 .. v10}, Lcom/carmore/carlife/TouchGuard;->filter(',
                '    move v11, p2\n    invoke-virtual/range {v0 .. v11}, Lcom/carmore/carlife/TouchGuard;->filter(')
    return once(m, 'IIIIIIII)Landroid/view/MotionEvent;', 'IIIIIIIIZ)Landroid/view/MotionEvent;')


def usb(m):
    # Time waiting separately from the two-part transfer. Rejected callers never
    # mutate the snapshot. No app locks or new monitors inside the transport.
    m = once(m, '    .locals 2\n    monitor-enter p0', f"""    .locals 5
    invoke-static {{p3}}, {TRACE}->usb([B){TRACE}
    move-result-object v2
    const-wide/16 v3, 0x0
    if-eqz v2, :cm_lock
    invoke-static {{}}, Landroid/os/SystemClock;->elapsedRealtime()J
    move-result-wide v3
    :cm_lock
    monitor-enter p0""")
    call = '    invoke-virtual {p0, p2, p3, p4}, Lo;->f(I[B[B)I\n    move-result v0'
    return once(m, call, f"""    if-eqz v2, :cm_transfer
    invoke-virtual {{v2, v3, v4}}, {TRACE}->acquired(J)V
    :cm_transfer
{call}
    if-eqz v2, :finish
    invoke-virtual {{v2, v0}}, {TRACE}->complete(I)V""")


def patch(root: Path) -> set:
    changes = {ACT: [('public final onTouchEvent(', no_event_log)],
               'qb2': [('public final f(Landroid/view/MotionEvent;', no_coordinates),
                       ('public final cmRoute(', route)],
               'o': [('public final declared-synchronized cmWrite(', usb)]}
    for name, actions in changes.items():
        path = root / (name+'.smali')
        text = path.read_text(encoding='utf-8')
        for sig, fn in actions:
            text = edit(text, '.method ' + sig, fn)
        path.write_text(text, encoding='utf-8')
    return {c + '.smali' for c in changes}
