"""D6. Disconnect local gestures and keep delayed touch writes on their own channel."""
from hashlib import sha256

from touch import ACTIVITY, GUARD, _once


def activity(s):
    # Save the actual SimpleOnGestureListener, not an unrelated detector.
    ctor = '    invoke-direct {v5}, Lsr0;-><init>()V'
    return _once(s, ctor, ctor + '\n    iput-object v5, v2, Lqb2;->cmLegacy:Lsr0;')


def manager(s):
    s = _once(s, '# instance fields', """# instance fields
.field public cmLegacy:Lsr0;
.field public volatile cmSocket:Lwk2;""")
    # The original l() runs on disconnect AND before registering the next listener.
    stop = '.method public final l()V\n    .registers 4'
    s = _once(s, stop, stop + """
    const/4 v0, 0x0
    invoke-direct {p0, v0}, Lqb2;->cmReset(Lwk2;)V""")
    # Wi-Fi can replace only the touch channel. Invalidate the previous gesture
    # before accepting the next actual down, without forcing a full reconnect.
    guard = '    iget-object v0, p0, Lqb2;->cmGuard:' + GUARD
    s = _once(s, guard, """    invoke-static {}, Lv00;->a()Lv00;
    move-result-object v0
    iget-object v0, v0, Lv00;->k:Lwk2;
    iget-object v1, p0, Lqb2;->cmSocket:Lwk2;
    if-eq v0, v1, :same_touch
    invoke-direct {p0, v0}, Lqb2;->cmReset(Lwk2;)V
    :same_touch
""" + guard)
    # Original h() packs the legacy release. Use its original protobuf writer
    # with a captured touch socket. The timer supplies the socket from creation.
    prefix, body = s.split('.method public final h(FF)V\n    .registers 6')
    body = _once(body, '    invoke-virtual {p1, v1}, Lv00;->m(Lnv;)I',
                 '    invoke-virtual {p0, p3, v1}, Lqb2;->cmSend(Lwk2;Lnv;)I')
    return prefix + """.method public final h(FF)V
    .locals 1
    iget-object v0, p0, Lqb2;->cmSocket:Lwk2;
    invoke-virtual {p0, p1, p2, v0}, Lqb2;->cmUp(FFLwk2;)V
    return-void
.end method

.method public final cmUp(FFLwk2;)V
    .registers 7""" + body + """
.method private cmReset(Lwk2;)V
    .locals 3
    iget-object v0, p0, Lqb2;->c:Ljava/lang/Object;
    monitor-enter v0
    :start
    iget-object v1, p0, Lqb2;->d:Ljava/util/ArrayDeque;
    invoke-virtual {v1}, Ljava/util/ArrayDeque;->clear()V
    iput-object p1, p0, Lqb2;->cmSocket:Lwk2;
    const/4 v1, 0x0
    iput-boolean v1, p0, Lqb2;->Z:Z
    monitor-exit v0
    :finish
    .catchall {:start .. :finish} :failed
    sput-boolean v1, Lsr0;->X:Z
    iget-object v1, p0, Lqb2;->cmLegacy:Lsr0;
    if-eqz v1, :detector
    invoke-virtual {v1}, Lsr0;->b()V
    :detector
    iget-object v1, p0, Lqb2;->cmGuard:Lcom/carmore/carlife/TouchGuard;
    iget-object v2, p0, Lqb2;->M0:Landroid/view/GestureDetector;
    invoke-virtual {v1, v2}, Lcom/carmore/carlife/TouchGuard;->reset(Landroid/view/GestureDetector;)V
    return-void
    :failed
    move-exception v1
    monitor-exit v0
    throw v1
.end method

# The 116 v00.m method loads the current socket then calls wk2.k. Write to the
# captured object only. A stale item's return code must not trigger Wi-Fi repair.
.method public final cmSend(Lwk2;Lnv;)I
    .locals 1
    iget-object v0, p0, Lqb2;->cmSocket:Lwk2;
    if-ne p1, v0, :stale
    invoke-static {}, Lv00;->a()Lv00;
    move-result-object v0
    iget-object v0, v0, Lv00;->k:Lwk2;
    if-ne p1, v0, :stale
    if-eqz p1, :missing
    invoke-virtual {p1, p2}, Lwk2;->k(Lnv;)I
    move-result v0
    return v0
    :missing
    const/4 v0, -0x1
    return v0
    :stale
    const/4 v0, 0x0
    return v0
.end method
"""


def sender(s):
    # Other s2 branches have unrelated jobs. Bind only its private sender.
    before, method = s.split('.method private final b()V\n    .registers 6')
    b, after = method.split('.end method', 1)
    poll = '    check-cast v2, Lpb2;'
    b = _once(b, poll, poll + '\n    iget-object v5, v0, Lqb2;->cmSocket:Lwk2;')
    b = _once(b, '    invoke-virtual {v1, v2}, Lv00;->m(Lnv;)I',
              '    invoke-virtual {v0, v5, v2}, Lqb2;->cmSend(Lwk2;Lnv;)I')
    # If the writer only returned after a channel replacement, leave the new
    # queue alone. A live failure still follows the original repair path.
    b = _once(b, '    :try_start_49', """    :try_start_49
    iget-object v2, v0, Lqb2;->cmSocket:Lwk2;
    if-ne v2, v5, :new_owner
    invoke-static {}, Lv00;->a()Lv00;
    move-result-object v2
    iget-object v2, v2, Lv00;->k:Lwk2;
    if-eqz v2, :same
    if-eq v2, v5, :same
    :new_owner
    monitor-exit v1
    goto :goto_4
    :same""")
    return before + '.method private final b()V\n    .registers 7' + b + '.end method' + after


def timer(s):
    # The old task used to cancel whatever timer happened to be in sr0.c
    # after I/O finished. It can now cancel only the one that created it.
    s = _once(s, '# instance fields', """# instance fields
.field private final cmTimer:Ljava/util/Timer;
.field private final cmSocket:Lwk2;""")
    s = _once(s, '    .registers 4', '    .registers 5')
    init = '    invoke-direct {p0}, Ljava/util/TimerTask;-><init>()V'
    s = _once(s, init, init + """
    iget-object v0, p1, Lsr0;->c:Ljava/util/Timer;
    iput-object v0, p0, Lrr0;->cmTimer:Ljava/util/Timer;
    invoke-static {}, Lqb2;->c()Lqb2;
    move-result-object v0
    iget-object v0, v0, Lqb2;->cmSocket:Lwk2;
    iput-object v0, p0, Lrr0;->cmSocket:Lwk2;""")
    s = _once(s, '.method public final run()V\n    .registers 5',
              '.method public final run()V\n    .registers 6')
    s = _once(s, '    if-eqz v1, :cond_1e', """    if-eqz v1, :cond_1e
    iget-object v4, p0, Lrr0;->cmTimer:Ljava/util/Timer;
    if-ne v1, v4, :cond_1e
    iget-object v1, v0, Lsr0;->d:Lrr0;
    if-ne v1, p0, :cond_1e
    invoke-virtual {v4}, Ljava/util/Timer;->cancel()V""")
    s = _once(s, '    invoke-virtual {v1, v2, v3}, Lqb2;->h(FF)V', """    iget-object v4, p0, Lrr0;->cmSocket:Lwk2;
    invoke-virtual {v1, v2, v3, v4}, Lqb2;->cmUp(FFLwk2;)V
    iget-object v1, v0, Lsr0;->d:Lrr0;
    if-ne v1, p0, :cond_1e""")
    return _once(s, '    invoke-virtual {v0}, Lsr0;->b()V', '')


def patch(root):
    edits = {'qb2': manager, ACTIVITY: activity, 's2': sender, 'rr0': timer}
    hashes = {'rr0': '98680d366d9745394e8c46764431b05485db62236e424fcebeef5073d09b2e82',
              's2': 'b2ad754bb3716eeea43e3f8b77a08914b7a539234a636771baf7da70b9dc6264'}
    for name, expected in hashes.items():
        if sha256((root/(name+'.smali')).read_bytes()).hexdigest() != expected:
            raise ValueError('Unexpected 116 gesture source: '+name)
    output = {name+'.smali': edit((root/(name+'.smali')).read_text()) for name,edit in edits.items()}
    for name, body in output.items():
        (root/name).write_text(body)
    return set(output)
