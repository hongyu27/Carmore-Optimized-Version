"""D5. Keep 116 touch messages, serialize each pending MOVE only after dequeue."""
from hashlib import sha256
from touch import _once

MOVE = 'Lcom/carmore/carlife/Move123;'

# Queue mutation is serialized by qb2.c, the same monitor as cmReset and s2.
# Only snapshots created by cmMove qualify. Even an opaque packet claiming
# action 2 is retained. At 33, discard the oldest MOVE, never a DOWN/UP/etc.
# Above 33, the existing queue necessarily holds only non-MOVE items. In that
# case check only the new tail, keeping per-input work bounded.
QUEUE = """
# If a stalled writer accumulates 64 critical events without a single MOVE,
# stop admitting NEW gestures. Never suppress the end of an admitted gesture.
.method private cmAdmitDown()V
    .locals 3
    iget-object v0, p0, Lqb2;->c:Ljava/lang/Object;
    monitor-enter v0
    :start
    iget-object v1, p0, Lqb2;->d:Ljava/util/ArrayDeque;
    invoke-virtual {v1}, Ljava/util/ArrayDeque;->size()I
    move-result v1
    const/16 v2, 0x40
    if-lt v1, v2, :ok
    invoke-static {}, @M->pressure()V
    const/4 v1, 0x1
    goto :set
    :ok
    const/4 v1, 0x0
    :set
    iput-boolean v1, p0, Lqb2;->cmSkip:Z
    monitor-exit v0
    :end
    .catchall {:start .. :end} :fail
    return-void
    :fail
    move-exception v1
    monitor-exit v0
    throw v1
.end method

.method public final a(Lnv;I)V
    .locals 4
    invoke-virtual {p0}, Lqb2;->b()V
    new-instance v1, Lpb2;
    invoke-direct {v1, p1, p2}, Lpb2;-><init>(Lnv;I)V
    iget-object v2, p0, Lqb2;->c:Ljava/lang/Object;
    monitor-enter v2
    :start
    iget-object v0, p0, Lqb2;->d:Ljava/util/ArrayDeque;
    invoke-virtual {v0, v1}, Ljava/util/ArrayDeque;->addLast(Ljava/lang/Object;)V
    invoke-static {v0}, Lqb2;->cmTrim(Ljava/util/ArrayDeque;)V
    invoke-virtual {v2}, Ljava/lang/Object;->notifyAll()V
    monitor-exit v2
    :end
    .catchall {:start .. :end} :fail
    return-void
    :fail
    move-exception v3
    monitor-exit v2
    throw v3
.end method

.method private static cmTrim(Ljava/util/ArrayDeque;)V
    .locals 3
    invoke-virtual {p0}, Ljava/util/ArrayDeque;->size()I
    move-result v0
    const/16 v1, 0x20
    if-le v0, v1, :done
    invoke-static {}, @M->pressure()V
    const/16 v1, 0x21
    if-eq v0, v1, :scan
    invoke-virtual {p0}, Ljava/util/ArrayDeque;->peekLast()Ljava/lang/Object;
    move-result-object v2
    check-cast v2, Lpb2;
    iget-object v2, v2, Lpb2;->cmMove:@M
    if-eqz v2, :done
    invoke-virtual {p0}, Ljava/util/ArrayDeque;->removeLast()Ljava/lang/Object;
    goto :removed
    :scan
    invoke-virtual {p0}, Ljava/util/ArrayDeque;->iterator()Ljava/util/Iterator;
    move-result-object v1
    :again
    invoke-interface {v1}, Ljava/util/Iterator;->hasNext()Z
    move-result v2
    if-eqz v2, :done
    invoke-interface {v1}, Ljava/util/Iterator;->next()Ljava/lang/Object;
    move-result-object v2
    check-cast v2, Lpb2;
    iget-object v2, v2, Lpb2;->cmMove:@M
    if-eqz v2, :again
    invoke-interface {v1}, Ljava/util/Iterator;->remove()V
    :removed
    add-int/lit8 v0, v0, -0x1
    :done
    invoke-static {v0}, @M->depth(I)V
    return-void
.end method

.method private cmMove(ILandroid/view/MotionEvent;III)V
    .locals 7
    iget-object v0, p0, Lqb2;->cmSocket:Lwk2;
    invoke-static/range {p1 .. p5}, @M->sample(ILandroid/view/MotionEvent;III)@M
    move-result-object v1
    invoke-virtual {p0}, Lqb2;->b()V
    iget-object v2, p0, Lqb2;->c:Ljava/lang/Object;
    monitor-enter v2
    :start
    iget-object v3, p0, Lqb2;->cmSocket:Lwk2;
    if-ne v3, v0, :done
    iget-object v3, p0, Lqb2;->d:Ljava/util/ArrayDeque;
    invoke-virtual {v3}, Ljava/util/ArrayDeque;->peekLast()Ljava/lang/Object;
    move-result-object v4
    check-cast v4, Lpb2;
    if-eqz v4, :push
    iget-object v4, v4, Lpb2;->cmMove:@M
    if-eqz v4, :push
    invoke-virtual {v4, v1}, @M->merge(@M)Z
    move-result v4
    if-nez v4, :done
    :push
    new-instance v4, Lpb2;
    const/4 v5, 0x0
    const/4 v6, 0x2
    invoke-direct {v4, v5, v6}, Lpb2;-><init>(Lnv;I)V
    iput-object v1, v4, Lpb2;->cmMove:@M
    invoke-virtual {v3, v4}, Ljava/util/ArrayDeque;->addLast(Ljava/lang/Object;)V
    invoke-static {v3}, Lqb2;->cmTrim(Ljava/util/ArrayDeque;)V
    invoke-virtual {v2}, Ljava/lang/Object;->notifyAll()V
    :done
    monitor-exit v2
    :end
    .catchall {:start .. :end} :fail
    return-void
    :fail
    move-exception v4
    monitor-exit v2
    throw v4
.end method

.method public final cmPacket(Lpb2;)Lnv;
    .locals 7
    iget-object v0, p1, Lpb2;->cmMove:@M
    if-nez v0, :pack
    iget-object v0, p1, Lpb2;->a:Lnv;
    return-object v0
    :pack
    const/4 v1, 0x2
    iget v2, v0, @M->x:I
    const/4 v3, 0x1
    iget v4, v0, @M->y:I
    iget v5, v0, @M->px:I
    iget v6, v0, @M->py:I
@PACK
    return-object p1
.end method
""".replace('@M', MOVE)


def manager(s):
    s = _once(s, '# instance fields', '# instance fields\n.field private volatile cmSkip:Z')
    reset = '    iput-boolean v1, p0, Lqb2;->Z:Z'
    prefix, tail = s.split('.method private cmReset(Lwk2;)V')
    s = prefix + '.method private cmReset(Lwk2;)V' + _once(tail, reset,
            reset + '\n    iput-boolean v1, p0, Lqb2;->cmSkip:Z')
    head, rest = s.split('.method public final a(Lnv;I)V')
    _, rest = rest.split('.end method', 1)
    start, tail = rest.split('.method public final f(Landroid/view/MotionEvent;)V')
    body, after = tail.split('.end method', 1)
    packet = body[body.index('    new-instance p1, Lnv;'):
                  body.index('    invoke-virtual {p0, p1, v1}, Lqb2;->a(Lnv;I)V')]
    if '0x68001' not in packet:
        raise ValueError('Unexpected touch packet')
    body = _once(body, '    move-result v1', '''    move-result v1
    if-nez v1, :other
    invoke-direct {p0}, Lqb2;->cmAdmitDown()V
    :other
    iget-boolean v7, p0, Lqb2;->cmSkip:Z
    if-eqz v7, :admitted
    const/4 v7, 0x1
    if-eq v1, v7, :ended
    const/4 v7, 0x3
    if-ne v1, v7, :skip
    :ended
    const/4 v7, 0x0
    iput-boolean v7, p0, Lqb2;->cmSkip:Z
    :skip
    return-void
    :admitted''')
    body = _once(body, '    :goto_36', """    :goto_36
    const/4 v7, 0x2
    if-ne v1, v7, :original
    move-object v1, p0
    move-object v3, p1
    invoke-direct/range {v1 .. v6}, Lqb2;->cmMove(ILandroid/view/MotionEvent;III)V
    return-void
    :original""")
    return (head + QUEUE.replace('@PACK', packet) + start +
            '.method public final f(Landroid/view/MotionEvent;)V' + body + '.end method' + after)


def patch(root):
    item = root/'pb2.smali'
    if sha256(item.read_bytes()).hexdigest() != 'a6b30404087a140067f352c8beb061dfad97541a671220240efd877d0d86f355':
        raise ValueError('Unexpected 116 pb2')
    edits = {
        'qb2.smali': manager((root/'qb2.smali').read_text()),
        'pb2.smali': _once(item.read_text(), '# instance fields',
                           '# instance fields\n.field public cmMove:' + MOVE),
        's2.smali': _once((root/'s2.smali').read_text(),
                          '    iget-object v2, v2, Lpb2;->a:Lnv;',
                          """    invoke-virtual {v0, v2}, Lqb2;->cmPacket(Lpb2;)Lnv;
    move-result-object v2"""),
    }
    for name, text in edits.items():
        (root/name).write_text(text)
    return set(edits)
