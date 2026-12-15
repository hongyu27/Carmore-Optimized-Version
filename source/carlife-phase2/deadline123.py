"""Own the shared six-channel allocation timeout by its attempt and timer."""
from pathlib import Path

from usb118 import once


_LATCH = 'Ljava/util/concurrent/CountDownLatch;'


def _locked(name, body):
    # r00 is the existing monitor for registerIfCurrent, projectionReady and
    # reset. Never acquire the v00 monitor here (install takes it before r00).
    return f"""
.method private {name}({_LATCH})V
    .locals 6
    invoke-static {{}}, Lr00;->a()Lr00;
    move-result-object v0
    monitor-enter v0
    :start
{body}
    :done
    monitor-exit v0
    :end
    .catchall {{:start .. :end}} :failed
    return-void
    :failed
    move-exception v1
    monitor-exit v0
    throw v1
.end method
"""


def manager(src):
    # Retire an outstanding attempt before resolving another address, and
    # retire on h() even when the socket waiter fails before schedule().
    publish = 'Lv00;->cmPublishAttempt(' + _LATCH + ')V'
    src = once(src, '    iput v1, p0, Lv00;->l:I\n\n    .line 3\n    .line 4\n    :try_start_3',
               '    invoke-direct {p0, v1}, ' + publish + '\n\n    .line 3\n    .line 4\n    :try_start_3')
    src = once(src, '    iput-object v9, p0, Lv00;->activeSocketAttempt:' + _LATCH,
               '    invoke-direct {p0, v9}, ' + publish)
    src = once(src, '    iput-object v1, p0, Lv00;->activeSocketAttempt:' + _LATCH +
               '\n\n    iput v0, p0, Lv00;->l:I', '    invoke-direct {p0, v1}, ' + publish)
    start = src.index('    iget-object v0, p0, Lv00;->n:Ljava/util/Timer;')
    old = src[start:src.index('    return-void', start)]
    if old.count('->schedule(Ljava/util/TimerTask;J)V') != 1 or '0x2710' not in old:
        raise ValueError('Unrecognized allocation timeout')
    src = once(src, old, '    invoke-direct {p0, v9}, Lv00;->cmArmDeadline(' + _LATCH + ')V\n')
    return src + _locked('cmPublishAttempt', """
    const/4 v1, 0x0
    iput v1, p0, Lv00;->l:I
    iput-object p1, p0, Lv00;->activeSocketAttempt:Ljava/util/concurrent/CountDownLatch;
    iget-object v2, p0, Lv00;->n:Ljava/util/Timer;
    if-eqz v2, :done
    iput-object v1, p0, Lv00;->n:Ljava/util/Timer;
    invoke-virtual {v2}, Ljava/util/Timer;->cancel()V""") + _locked('cmArmDeadline', """
    if-eqz p1, :done
    iget-object v1, p0, Lv00;->activeSocketAttempt:Ljava/util/concurrent/CountDownLatch;
    if-ne v1, p1, :done
    iget-object v1, p0, Lv00;->n:Ljava/util/Timer;
    if-nez v1, :done
    new-instance v1, Ljava/util/Timer;
    invoke-direct {v1}, Ljava/util/Timer;-><init>()V
    iput-object v1, p0, Lv00;->n:Ljava/util/Timer;
    new-instance v2, Lu00;
    const/4 v3, 0x0
    invoke-direct {v2, p0, v3}, Lu00;-><init>(Lv00;I)V
    const-wide/16 v3, 0x2710
    invoke-virtual {v1, v2, v3, v4}, Ljava/util/Timer;->schedule(Ljava/util/TimerTask;J)V""")


def task(src):
    # Case 1 is the repeating heartbeat. Only the one-shot case captures
    # references. All captures occur under the lock in cmArmDeadline.
    src = once(src, '# instance fields', """# instance fields
.field private final cmTimer:Ljava/util/Timer;
.field private final cmAttempt:Ljava/util/concurrent/CountDownLatch;""")
    ctor = '    invoke-direct {p0}, Ljava/util/TimerTask;-><init>()V'
    src = once(src, ctor, ctor + """
    if-nez p2, :done
    iget-object p2, p1, Lv00;->n:Ljava/util/Timer;
    iput-object p2, p0, Lu00;->cmTimer:Ljava/util/Timer;
    iget-object p2, p1, Lv00;->activeSocketAttempt:Ljava/util/concurrent/CountDownLatch;
    iput-object p2, p0, Lu00;->cmAttempt:Ljava/util/concurrent/CountDownLatch;
    :done""")
    start = src.index('    :pswitch_a2\n')
    end = src.index('    :pswitch_data_fe\n', start)
    old = src[start:end]
    if old.count('Timer;->cancel()') != 2 or 'socket alloc timeout (10000ms)' not in old:
        raise ValueError('Unexpected timer case')
    # Cancel only the verified timer before logging/reset. Reset is reentrant
    # under r00 and invokes h(), so the release path now sees n == null.
    return once(src, old, """
    :pswitch_a2
    invoke-static {}, Lr00;->a()Lr00;
    move-result-object v0
    monitor-enter v0
    :deadline
    iget-object v1, p0, Lu00;->d:Lv00;
    iget-object v3, p0, Lu00;->cmTimer:Ljava/util/Timer;
    if-eqz v3, :done
    iget-object v4, v1, Lv00;->n:Ljava/util/Timer;
    if-ne v3, v4, :done
    iget-object v4, p0, Lu00;->cmAttempt:Ljava/util/concurrent/CountDownLatch;
    if-eqz v4, :done
    iget-object v5, v1, Lv00;->activeSocketAttempt:Ljava/util/concurrent/CountDownLatch;
    if-ne v4, v5, :done
    const/4 v4, 0x0
    iput-object v4, v1, Lv00;->n:Ljava/util/Timer;
    invoke-virtual {v3}, Ljava/util/Timer;->cancel()V
    iget-boolean v3, v0, Lr00;->i:Z
    if-nez v3, :done
    iget v3, v1, Lv00;->l:I
    if-lez v3, :done
    const/4 v4, 0x6
    if-ge v3, v4, :done
    new-instance v4, Ljava/lang/StringBuilder;
    const-string v5, "socket alloc timeout (10000ms), reset to reconnect: connected="
    invoke-direct {v4, v5}, Ljava/lang/StringBuilder;-><init>(Ljava/lang/String;)V
    invoke-virtual {v4, v3}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;
    const-string v5, "/6"
    invoke-virtual {v4, v5}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    invoke-virtual {v4}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;
    move-result-object v4
    invoke-static {v2, v4}, Lta1;->k(Ljava/lang/String;Ljava/lang/String;)V
    invoke-virtual {v0}, Lr00;->c()V
    :done
    monitor-exit v0
    :end
    .catchall {:deadline .. :end} :failed
    return-void
    :failed
    move-exception v1
    monitor-exit v0
    throw v1

""")


def patch(root: Path) -> set:
    edits = {name+'.smali': edit((root/(name+'.smali')).read_text())
             for name, edit in (('v00', manager), ('u00', task))}
    for name, content in edits.items():
        (root/name).write_text(content)
    return set(edits)
