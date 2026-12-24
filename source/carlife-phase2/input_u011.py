"""U011. Defer modern CarLife tap/pinch serialization to the existing MOVE writer."""
from pathlib import Path
from move123 import MOVE
from usb118 import once
from wireless import edit

OLD = 'cmMove(ILandroid/view/MotionEvent;III)V'
NEW = 'cmMove(ILandroid/view/MotionEvent;IIIILwk2;)V'


def capture(m):
    # v8 is free through coordinate conversion. Save the owner before doing any
    # admission/mapping work, so a reset cannot reassign this input to a new link.
    read = '    invoke-virtual {p1}, Landroid/view/MotionEvent;->getAction()I'
    m = once(m, read, '    iget-object v8, p0, Lqb2;->cmSocket:Lwk2;\n' + read)
    # Preserve raw POINTER_DOWN/UP including index bits. Unrecognized events keep
    # the original 116 encoder. The gesture detector has its own path in cmRoute.
    return once(m, f"""    if-ne v1, v7, :original
    move-object v1, p0
    move-object v3, p1
    invoke-direct/range {{v1 .. v6}}, Lqb2;->{OLD}
    return-void
    :original""", f"""    if-ne v1, v7, :cm_other
    :cm_capture
    move v7, v1
    move-object v1, p0
    move-object v3, p1
    invoke-direct/range {{v1 .. v8}}, Lqb2;->{NEW}
    return-void
    :cm_other
    const/4 v7, 0x3
    if-le v1, v7, :cm_capture
    and-int/lit16 v0, v1, 0xff
    const/4 v7, 0x5
    if-eq v0, v7, :cm_capture
    const/4 v7, 0x6
    if-eq v0, v7, :cm_capture""")


def enqueue(m):
    # sample() copies primitive values synchronously. Keep the old missing-link
    # recovery when both sockets are null. A changed owner always cancels input.
    m = once(m, OLD, NEW)
    current = '    iget-object v0, p0, Lqb2;->cmSocket:Lwk2;'
    m = once(m, current, current + '\n    if-ne v0, p7, :cm_stale')
    m = once(m, '    return-void', '    :cm_stale\n    return-void')
    # b() normally acquires the same lock just to inspect X and Y. Keep its
    # original cold-start / restart logic, including the existing watchdog.
    m = once(m, '    invoke-virtual {p0}, Lqb2;->b()V\n', '')
    m = once(m, '    if-ne v3, v0, :done', """    if-ne v3, v0, :done
    iget-object v3, p0, Lqb2;->X:Ljava/lang/Thread;
    if-eqz v3, :cm_start
    invoke-virtual {v3}, Ljava/lang/Thread;->isAlive()Z
    move-result v3
    if-eqz v3, :cm_start
    iget-object v3, p0, Lqb2;->Y:Ljava/util/Timer;
    if-nez v3, :cm_ready
    :cm_start
    invoke-virtual {p0}, Lqb2;->b()V
    :cm_ready""")
    # Only a real MOVE can modify another MOVE. A critical snapshot lives in a
    # separate field, never seen by merge() or either pressure path in cmTrim.
    peek = '    invoke-virtual {v3}, Ljava/util/ArrayDeque;->peekLast()Ljava/lang/Object;'
    m = once(m, peek, '    const/4 v6, 0x2\n    if-ne p6, v6, :push\n' + peek)
    return once(m, f"""    const/4 v6, 0x2
    invoke-direct {{v4, v5, v6}}, Lpb2;-><init>(Lnv;I)V
    iput-object v1, v4, Lpb2;->cmMove:{MOVE}""", f"""    invoke-direct {{v4, v5, p6}}, Lpb2;-><init>(Lnv;I)V
    if-ne p6, v6, :cm_critical
    iput-object v1, v4, Lpb2;->cmMove:{MOVE}
    goto :cm_append
    :cm_critical
    iput-object v1, v4, Lpb2;->cmTouch:{MOVE}
    :cm_append""")


def packet(m):
    # Both snapshots reuse the exact 0x68001 builder. Opaque packets (even
    # those with action 2) still use their original serialized object.
    m = once(m, '    if-nez v0, :pack', f"""    if-nez v0, :pack
    iget-object v0, p1, Lpb2;->cmTouch:{MOVE}
    if-nez v0, :pack""")
    return once(m, '    const/4 v1, 0x2', '    iget v1, p1, Lpb2;->b:I')


def patch(root: Path) -> set:
    owner, item = root / 'qb2.smali', root / 'pb2.smali'
    manager = edit(owner.read_text(), '.method public final f(Landroid/view/MotionEvent;', capture)
    manager = edit(manager, '.method private ' + OLD, enqueue)
    manager = edit(manager, '.method public final cmPacket(', packet)
    field = '.field public cmMove:' + MOVE
    wrapper = once(item.read_text(), field, field + '\n.field public cmTouch:' + MOVE)
    owner.write_text(manager)
    item.write_text(wrapper)
    return {owner.name, item.name}
