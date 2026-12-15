"""Bind CarLife touch timeout, Wi-Fi repair and queue cleanup to the failed write."""
from hashlib import sha256

from touch import _once

ATTEMPT = 'Ljava/util/concurrent/CountDownLatch;'
REPAIR = '(Lwk2;' + ATTEMPT + ')'


def sender(source):
    # gesture121 captures v5 at dequeue. Publish the stamp before Z, under the
    # same lock as cmReset. Preserve move123's packet selection and the writer.
    header = '.method private final b()V\n    .registers 7'
    prefix, rest = source.split(header)
    body, suffix = rest.split('.end method', 1)
    start = body.index('    .line 43\n', body.index('Lqb2;->cmSocket:Lwk2;'))
    end = body.index('    .line 58\n', start)
    body = body[:start] + """
    invoke-static {}, Lv00;->a()Lv00;
    move-result-object v6
    iget-object v6, v6, Lv00;->activeSocketAttempt:Ljava/util/concurrent/CountDownLatch;
    invoke-static {}, Ljava/lang/System;->nanoTime()J
    move-result-wide v3
    iput-wide v3, v0, Lqb2;->C0:J
    const/4 v3, 0x1
    iput-boolean v3, v0, Lqb2;->Z:Z
    monitor-exit v1
    :try_end_2c
    .catchall {:try_start_21 .. :try_end_2c} :catchall_1f

    :try_start_35
""" + body[end:]
    # A missing socket can legitimately trigger recovery, but only if the
    # projection attempt that owned the failed write still exists.
    current = '    iget-object v2, v2, Lv00;->k:Lwk2;'
    body = _once(body, current, """    iget-object v3, v2, Lv00;->activeSocketAttempt:Ljava/util/concurrent/CountDownLatch;
    if-ne v3, v6, :new_owner
""" + current)
    body = _once(body, '    invoke-virtual {v0}, Lqb2;->k()V',
                 '    invoke-virtual {v0, v5, v6}, Lqb2;->k' + REPAIR + 'V')
    return prefix + '.method private final b()V\n    .registers 8' + body + '.end method' + suffix


def manager(source):
    source = _once(source, '.field public Y:Ljava/util/Timer;',
                   '.field public volatile Y:Ljava/util/Timer;')
    prefix, rest = source.split('.method public final k()V\n    .registers 9')
    body, suffix = rest.split('.end method', 1)
    body = _once(body, '    iput-wide v0, p0, Lqb2;->D0:J', '')
    body = _once(body, 'invoke-virtual {v0}, Lv00;->beginWifiTouchRepair()',
                 'invoke-virtual {v0, p1, p2}, Lv00;->beginWifiTouchRepair' + REPAIR)
    # The old socket's close may take time. Recheck before using the global
    # Wi-Fi endpoint. A rejected repair must not consume the retry interval.
    endpoint = '    sget-object v3, Lv00;->r:Ljava/lang/String;'
    body = _once(body, endpoint, """    iget-object v3, v0, Lv00;->activeSocketAttempt:Ljava/util/concurrent/CountDownLatch;
    if-ne v3, v7, :cond_7d
    iget-object v3, v0, Lv00;->k:Lwk2;
    if-nez v3, :cond_7d
    sget v3, Lv00;->p:I
    const/4 v4, 0x5
    if-ne v3, v4, :cond_7d
    invoke-static {}, Lr00;->a()Lr00;
    move-result-object v3
    iget-boolean v3, v3, Lr00;->i:Z
    if-eqz v3, :cond_7d
    invoke-static {}, Landroid/os/SystemClock;->elapsedRealtime()J
    move-result-wide v3
    iput-wide v3, p0, Lqb2;->D0:J
""" + endpoint)
    success = '    const-string v0, "touch socket reconnected"'
    body = _once(body, success, """    invoke-direct {p0, v0, v7}, Lqb2;->cmDropStaleTouches(Lv00;Ljava/util/concurrent/CountDownLatch;)V
""" + success)
    start = body.index('    .line 92\n', body.index('    :try_end_56'))
    end = body.index('    :catch_6a', start)
    body = body[:start] + '    return-void\n\n' + body[end:]
    header = '.method public final k' + REPAIR + 'V\n    .registers 11'
    return prefix + header + body + '.end method' + suffix + """

# cmRoute resets the gesture and publishes a replacement owner before its
# first down. A repair completion arriving later must preserve that down.
.method private cmDropStaleTouches(Lv00;Ljava/util/concurrent/CountDownLatch;)V
    .locals 3
    iget-object v0, p0, Lqb2;->c:Ljava/lang/Object;
    monitor-enter v0
    :start
    iget-object v1, p1, Lv00;->activeSocketAttempt:Ljava/util/concurrent/CountDownLatch;
    if-ne v1, p2, :done
    iget-object v1, p0, Lqb2;->cmSocket:Lwk2;
    iget-object v2, p1, Lv00;->k:Lwk2;
    if-eq v1, v2, :done
    iget-object v1, p0, Lqb2;->d:Ljava/util/ArrayDeque;
    invoke-virtual {v1}, Ljava/util/ArrayDeque;->clear()V
    :done
    monitor-exit v0
    :end
    .catchall {:start .. :end} :failed
    return-void
    :failed
    move-exception v1
    monitor-exit v0
    throw v1
.end method
"""


def connection(source):
    # Serialize validation and detach with installProjectionSocket. If the
    # watchdog already detached this socket there is nothing left to close.
    name = '.method public final declared-synchronized beginWifiTouchRepair()' + ATTEMPT
    prefix, rest = source.split(name + '\n    .registers 3')
    body, suffix = rest.split('.end method', 1)
    socket = '    iget-object v1, p0, Lv00;->k:Lwk2;'
    body = _once(body, socket, '    if-ne v0, p2, :cond_22\n' + socket)
    body = _once(body, '    if-eqz v1, :cond_23', """    if-eqz v1, :cond_23
    if-ne v1, p1, :cond_22""")
    body = _once(body, """    invoke-virtual {v1}, Lwk2;->i()V

    invoke-direct {p0}, Lv00;->countProjectionChannels()V

    iget-object v0, p0, Lv00;->activeSocketAttempt:Ljava/util/concurrent/CountDownLatch;""",
                 """    invoke-direct {p0}, Lv00;->countProjectionChannels()V
    move-object v0, p2""")
    body = _once(body, '    :cond_22', '    :cond_22\n    const/4 v1, 0x0')
    body = _once(body, '    return-object v0', """    if-eqz v0, :done
    if-eqz v1, :done
    invoke-virtual {v1}, Lwk2;->i()V
    :done
    return-object v0""")
    header = '.method public final beginWifiTouchRepair' + REPAIR + ATTEMPT + '\n    .registers 5'
    return prefix + header + body + '.end method' + suffix + """

# Lock order follows connection teardown. Do not call the socket or log while
# either monitor is held. The caller owns only the detached object on return.
.method final cmTakeBlockedTouch(Lqb2;Ljava/util/Timer;J)Lwk2;
    .locals 5
    const/4 v1, 0x0
    monitor-enter p0
    :acquire
    iget-object v0, p1, Lqb2;->c:Ljava/lang/Object;
    monitor-enter v0
    :check
    .catchall {:acquire .. :check} :outer_fail
    if-eqz p2, :leave
    iget-object v2, p1, Lqb2;->Y:Ljava/util/Timer;
    if-ne v2, p2, :leave
    iget-boolean v2, p1, Lqb2;->Z:Z
    if-eqz v2, :leave
    iget-wide v2, p1, Lqb2;->C0:J
    cmp-long v4, v2, p3
    if-nez v4, :leave
    iget-object v2, p1, Lqb2;->cmSocket:Lwk2;
    if-eqz v2, :leave
    iget-object v3, p0, Lv00;->k:Lwk2;
    if-ne v2, v3, :leave
    iput-object v1, p0, Lv00;->k:Lwk2;
    move-object v1, v2
    invoke-direct {p0}, Lv00;->countProjectionChannels()V
    :leave
    monitor-exit v0
    :release
    .catchall {:check .. :release} :inner_fail
    goto :finish
    :inner_fail
    move-exception v1
    monitor-exit v0
    throw v1
    :finish
    monitor-exit p0
    :end
    .catchall {:release .. :end} :outer_fail
    return-object v1
    :outer_fail
    move-exception v0
    monitor-exit p0
    throw v0
.end method
"""


def watchdog(source):
    # zb1 is also used for the connection page's timeout (switch case 0).
    # Capture the Timer only on the touch path. Keep case 0 unchanged.
    source = _once(source, '# instance fields', """# instance fields
.field private final cmTimer:Ljava/util/Timer;""")
    ctor = '    invoke-direct {p0}, Ljava/util/TimerTask;-><init>()V'
    source = _once(source, ctor, ctor + """
    if-eqz p2, :created
    check-cast p1, Lqb2;
    iget-object p1, p1, Lqb2;->Y:Ljava/util/Timer;
    iput-object p1, p0, Lzb1;->cmTimer:Ljava/util/Timer;
    :created""")
    source = _once(source, '    .registers 6', '    .registers 9')
    start = source.index('    iget-boolean v0, v0, Lqb2;->Z:Z')
    end = source.index('    :try_end_34', start)
    return source[:start] + """    iget-boolean v1, v0, Lqb2;->Z:Z
    if-eqz v1, :cond_40
    iget-wide v2, v0, Lqb2;->C0:J
    invoke-static {}, Ljava/lang/System;->nanoTime()J
    move-result-wide v4
    sub-long/2addr v4, v2
    const-wide/32 v6, 0x1dcd6500
    cmp-long v1, v4, v6
    if-lez v1, :cond_40
    :try_start_2a
    invoke-static {}, Lv00;->a()Lv00;
    move-result-object v1
    iget-object v4, p0, Lzb1;->cmTimer:Ljava/util/Timer;
    invoke-virtual {v1, v0, v4, v2, v3}, Lv00;->cmTakeBlockedTouch(Lqb2;Ljava/util/Timer;J)Lwk2;
    move-result-object v1
    if-eqz v1, :cond_40
    invoke-virtual {v1}, Lwk2;->i()V
    const-string v0, "TouchListenerManager"
    const-string v1, "touch write blocked > 500ms, abort touch socket"
    invoke-static {v0, v1}, Lta1;->b(Ljava/lang/String;Ljava/lang/String;)V
""" + source[end:]


def patch(root):
    edits = {'s2': sender, 'qb2': manager, 'v00': connection, 'zb1': watchdog}
    hashes = {'v00': 'fe5365a387f93edf36a5d31acc0d0deaf5beaaa400a975ec22ce0bad61d541ec',
              'zb1': '3e83808d5e09d9cfe73846c1d333142dac7e957a593c1c56af3a43b98774182f'}
    for name, expected in hashes.items():
        if sha256((root / (name + '.smali')).read_bytes()).hexdigest() != expected:
            raise ValueError('Unexpected 116 touch repair source: ' + name)
    output = {name + '.smali': edit((root / (name + '.smali')).read_text())
              for name, edit in edits.items()}
    for name, text in output.items():
        (root / name).write_text(text)
    return set(output)
