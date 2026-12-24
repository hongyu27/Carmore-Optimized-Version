"""U011. Cancel blocked input on pause and isolate late display-worker callbacks."""
from render import CODEC, once
from wireless import edit

INFO = CODEC[:-1] + '$BufferInfo;'
DRAIN = 'o(' + CODEC + 'I)V'
OWNED = 'o(' + CODEC + 'ILk;)V'
ACTIVE = 'Lk;->cmCurrent()Z'


def pause(m):
    # The producer owns H while dequeuing. Mark that producer before waiting
    # for H. Never leave a pending pause on a replacement producer.
    m = once(m, '    if-nez v2, :done\n    :lock', '''    if-nez v2, :done
    const/4 v2, 0x1
    iput-boolean v2, v0, La70;->cmPausing:Z
    :lock''')
    return once(m, '    :try_start_pause', '''    :try_start_pause
    if-eqz v0, :check_owner
    const/4 v2, 0x0
    iput-boolean v2, v0, La70;->cmPausing:Z
    :check_owner''')


def input_wait(m):
    # 25 ms divides both original budgets and their halfway recovery points.
    # A successful dequeue must always use its index even during a pause.
    m = once(m, 'const-wide/32 v5, 0x186a0','const-wide/16 v5, 0x61a8')
    m = once(m, 'const v5, 0x186a0','const/16 v5, 0x61a8')
    return once(m, '    if-ne v5, v6, :cm_cancel', '''    if-ne v5, v6, :cm_cancel
    iget-boolean v6, v5, La70;->cmPausing:Z
    if-nez v6, :cm_cancel''')


# A() joins for at most 200 ms. A delayed callback can outlive that join.
# Keep this thread on the original codec even if b70 publishes another codec
# before stopping the old thread. Never take H on the display thread.
CURRENT = f'''
.method public final cmCurrent()Z
    .locals 3
    iget-boolean v0, p0, Lk;->d:Z
    if-eqz v0, :stale
    iget-object v0, p0, Lk;->Y:Ljava/lang/Object;
    check-cast v0, Lb70;
    iget v1, p0, Lk;->X:I
    iget v2, v0, Lb70;->M:I
    if-ne v1, v2, :stale
    iget-object v1, p0, Lk;->cmCodec:{CODEC}
    if-eqz v1, :stale
    iget-object v2, v0, Lb70;->b:{CODEC}
    if-ne v1, v2, :stale
    const/4 v0, 0x1
    return v0
    :stale
    const/4 v0, 0x0
    return v0
.end method
'''


def bind(m):
    anchor = '    iput p2, p0, Lk;->X:I'
    return once(m, anchor, anchor + f'''
    iget-object v0, p1, Lb70;->b:{CODEC}
    iput-object v0, p0, Lk;->cmCodec:{CODEC}
    new-instance v0, {INFO}
    invoke-direct {{v0}}, {INFO}-><init>()V
    iput-object v0, p0, Lk;->cmInfo:{INFO}''')


def display(m):
    # k also implements an unrelated USB worker. Only change the display arm.
    def guard(reg):
        return f'''    invoke-virtual {{v1}}, {ACTIVE}
    move-result {reg}
    if-eqz {reg}, :cond_ee'''
    a = m.index('    :try_start_1d\n')
    b = m.index('    if-nez v0, :cond_48',a)
    m = once(m, m[a:b], f'''    :try_start_1d
    iget-object v0, v1, Lk;->cmCodec:{CODEC}
''')
    a = m.index('    :cond_48\n')
    b = m.index('    invoke-virtual {v0, v9, v4, v5}',a)
    m = once(m, m[a:b], f'''    :cond_48
{guard("v9")}
    iget-object v9, v1, Lk;->cmInfo:{INFO}
''')
    m = once(m, '    invoke-virtual {v10, v0, v9}, Lb70;->' + DRAIN,
             '    invoke-virtual {v10, v0, v9, v1}, Lb70;->' + OWNED + '\n' + guard('v9'))
    m = once(m, '    :try_start_60\n', '    :try_start_60\n' + guard('v0') + '\n')
    m = once(m, '    if-lt v9, v0, :cond_f', '    if-lt v9, v0, :cond_f\n' + guard('v0'))
    # Reset the count in s() only after it has rechecked the owner under H.
    a = m.index('    .line 211\n')
    b = m.index('    .line 218\n',a)
    if 'iput v6, v0, Lb70;->L:I' not in m[a:b]:
        raise ValueError('Missing display reset counter')
    m = once(m, m[a:b], '')
    return once(m, '    goto :goto_f\n','    goto/16 :goto_f\n')


def drain(m):
    m = once(m, DRAIN, OWNED)
    m = once(m, '    .registers 10', '    .registers 11')
    info = ', p0, Lb70;->V:' + INFO
    if m.count(info) != 3:
        raise ValueError('Unexpected display buffer reads')
    m = m.replace(info, ', p3, Lk;->cmInfo:' + INFO)
    anchor = '    invoke-virtual {p1, p2, v0}, ' + CODEC + '->releaseOutputBuffer(IZ)V'
    m = once(m, anchor, anchor + f'''
    invoke-virtual {{p3}}, {ACTIVE}
    move-result v2
    if-eqz v2, :cond_90''')
    # A stale positive result still belongs to the original codec. Return
    # the index without rendering. k catches IllegalStateException on teardown.
    return once(m, '    :goto_0\n', f'''    :goto_0
    invoke-virtual {{p3}}, {ACTIVE}
    move-result v0
    if-nez v0, :cm_live
    if-ltz p2, :cond_90
    invoke-virtual {{p1, p2, v0}}, {CODEC}->releaseOutputBuffer(IZ)V
    return-void
    :cm_live
''')


def reset(m):
    # The worker can be stopped while waiting for H, without M changing.
    # A cancelled reset must not clear the new worker's failure count.
    trigger = '    invoke-virtual {p0}, Lb70;->u()V'
    return once(m, trigger, f'''    iget-object v0, p0, Lb70;->e:Lk;
    if-eqz v0, :cm_unlock
    invoke-static {{}}, Ljava/lang/Thread;->currentThread()Ljava/lang/Thread;
    move-result-object v2
    if-ne v0, v2, :cm_unlock
    invoke-virtual {{v0}}, {ACTIVE}
    move-result v2
    if-eqz v2, :cm_unlock
    const/4 v2, 0x0
    iput v2, p0, Lb70;->L:I
{trigger}
    :cm_unlock''')


def patch(root):
    reader, decoder, screen = (root/name for name in ('a70.smali','b70.smali','k.smali'))
    r = once(reader.read_text(), '# instance fields', '# instance fields\n.field public volatile cmPausing:Z')
    d = decoder.read_text()
    for sig, change in [('p()V',pause), ('l(I[B)V',input_wait), (DRAIN,drain), ('s(I)V',reset)]:
        d = edit(d, '.method public final ' + sig, change)
    k = once(screen.read_text(), '# instance fields', f'''# instance fields
.field public final cmCodec:{CODEC}
.field public final cmInfo:{INFO}''')
    k = edit(k,'.method public constructor <init>(Lb70;I)V',bind)
    k = edit(k,'.method public final run()V',display)
    reader.write_text(r)
    decoder.write_text(d)
    screen.write_text(k + CURRENT)
    return {reader.name, decoder.name, screen.name}
