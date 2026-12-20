"""Bind CarLife MD_EXIT to its command channel through main-thread delivery."""
from pathlib import Path

from usb118 import REC, once


# One slot for the latest connection. A fresh attempt owns it by its unique
# six-channel latch. The reader can replace only its own latch with the exact
# decoded message queued to mv. Neither a late EOF nor a socket exception
# creates a message or erases one still waiting for the main thread.
def manager(src):
    anchor = '    iput-object p1, p0, Lv00;->activeSocketAttempt:Ljava/util/concurrent/CountDownLatch;'
    return once(src, anchor, anchor + """
    if-eqz p1, :cm_no_new_owner
    invoke-static {p1}, LCarMoreProjectionRecovery;->cmOwnPhoneExit(Ljava/util/concurrent/CountDownLatch;)V
    :cm_no_new_owner""")


def channel(src):
    src = once(src, '# instance fields', """# instance fields
.field public cmPhoneAttempt:Ljava/util/concurrent/CountDownLatch;""")
    # registerIfCurrent has accepted Cmd, and Thread.start publishes its owner.
    anchor = '    invoke-direct {v0, p0}, Lx00;-><init>(Lwk2;)V'
    return once(src, anchor, anchor + """
    iput-object p1, p0, Lwk2;->cmPhoneAttempt:Ljava/util/concurrent/CountDownLatch;""")


def reader(src):
    # The command reader is a worker. Never tear down here or treat ordinary
    # control/video socket failures as an explicit stop.
    anchor = '    invoke-static {v4, v6, v6, v3}, Lui1;->b(IIILnv;)V'
    return once(src, anchor, """    const v5, 0x10059
    if-ne v4, v5, :cm_dispatch
    iget-object v5, v0, Lwk2;->cmPhoneAttempt:Ljava/util/concurrent/CountDownLatch;
    invoke-static {v5, v3}, LCarMoreProjectionRecovery;->cmMarkPhoneExit(Ljava/util/concurrent/CountDownLatch;Lnv;)Z
    move-result v5
    if-eqz v5, :goto_4e1
    :cm_dispatch
""" + anchor)


def handler(src):
    return once(src, '    invoke-static {}, LCarMoreProjectionRecovery;->phoneExited()V',
                """    iget-object v0, v0, Landroid/os/Message;->obj:Ljava/lang/Object;
    invoke-static {v0}, LCarMoreProjectionRecovery;->cmDispatchPhoneExit(Ljava/lang/Object;)V""")


def packet(src):
    # The exact decoded object is the ticket. Never look up and dispatch
    # whichever (possibly newer) exit happens to be pending when run() starts.
    src = once(src, '# static fields', '.implements Ljava/lang/Runnable;\n\n# static fields')
    return src + """
.method public final run()V
    .locals 0
    invoke-static {p0}, LCarMoreProjectionRecovery;->cmDispatchPhoneExit(Ljava/lang/Object;)V
    return-void
.end method
"""


def recovery(src):
    anchor = '    sput-object v0, LCarMoreProjectionRecovery;->state:Ljava/lang/Object;'
    src = once(src, '# static fields', """# static fields
.field private static final cmPhoneExit:Ljava/util/concurrent/atomic/AtomicReference;
.field private static volatile cmPhoneMode:I""")
    src = once(src, anchor, anchor + """
    new-instance v0, Ljava/util/concurrent/atomic/AtomicReference;
    invoke-direct {v0}, Ljava/util/concurrent/atomic/AtomicReference;-><init>()V
    sput-object v0, LCarMoreProjectionRecovery;->cmPhoneExit:Ljava/util/concurrent/atomic/AtomicReference;""")
    return src + """

# Explicit selection retires even a decoded exit waiting on the UI queue.
.method public static cmResetPhoneExit()V
    .locals 2
    sget-object v0, LCarMoreProjectionRecovery;->cmPhoneExit:Ljava/util/concurrent/atomic/AtomicReference;
    const/4 v1, 0x0
    invoke-virtual {v0, v1}, Ljava/util/concurrent/atomic/AtomicReference;->set(Ljava/lang/Object;)V
    return-void
.end method

# Non-null attempts are published serially by v00.cmPublishAttempt under r00.
.method public static cmOwnPhoneExit(Ljava/util/concurrent/CountDownLatch;)V
    .locals 1
    invoke-static {}, LCarMoreProjectionRecovery;->cmResetPhoneExit()V
    sget v0, Lv00;->p:I
    sput v0, LCarMoreProjectionRecovery;->cmPhoneMode:I
    sget-object v0, LCarMoreProjectionRecovery;->cmPhoneExit:Ljava/util/concurrent/atomic/AtomicReference;
    invoke-virtual {v0, p0}, Ljava/util/concurrent/atomic/AtomicReference;->set(Ljava/lang/Object;)V
    return-void
.end method

.method public static cmMarkPhoneExit(Ljava/util/concurrent/CountDownLatch;Lnv;)Z
    .locals 3
    if-eqz p0, :skip
    if-eqz p1, :skip
    sget-object v0, LCarMoreProjectionRecovery;->cmPhoneExit:Ljava/util/concurrent/atomic/AtomicReference;
    invoke-virtual {v0, p0, p1}, Ljava/util/concurrent/atomic/AtomicReference;->compareAndSet(Ljava/lang/Object;Ljava/lang/Object;)Z
    move-result v0
    if-eqz v0, :done
    # CarlifeActivity.onDestroy clears mv's entire queue. Post the same ticket
    # independently on the main looper for wireless only, without retaining a view.
    sget v1, LCarMoreProjectionRecovery;->cmPhoneMode:I
    const/4 v2, 0x5
    if-ne v1, v2, :done
    new-instance v1, Landroid/os/Handler;
    invoke-static {}, Landroid/os/Looper;->getMainLooper()Landroid/os/Looper;
    move-result-object v2
    invoke-direct {v1, v2}, Landroid/os/Handler;-><init>(Landroid/os/Looper;)V
    invoke-virtual {v1, p1}, Landroid/os/Handler;->post(Ljava/lang/Runnable;)Z
    :done
    return v0
    :skip
    const/4 v0, 0x0
    return v0
.end method

.method public static cmPhoneExitPending()Z
    .locals 2
    sget v0, LCarMoreProjectionRecovery;->cmPhoneMode:I
    const/4 v1, 0x5
    if-ne v0, v1, :no
    sget v0, Lv00;->p:I
    if-ne v0, v1, :no
    sget-object v0, LCarMoreProjectionRecovery;->cmPhoneExit:Ljava/util/concurrent/atomic/AtomicReference;
    invoke-virtual {v0}, Ljava/util/concurrent/atomic/AtomicReference;->get()Ljava/lang/Object;
    move-result-object v0
    instance-of v0, v0, Lnv;
    return v0
    :no
    const/4 v0, 0x0
    return v0
.end method

# Both deliveries run serially on the main looper. Only the first can consume
# the matching ticket. USB keeps its original mv delivery.
.method public static cmDispatchPhoneExit(Ljava/lang/Object;)V
    .locals 3
    instance-of v0, p0, Lnv;
    if-eqz v0, :done
    sget v0, LCarMoreProjectionRecovery;->cmPhoneMode:I
    sget v1, Lv00;->p:I
    if-ne v0, v1, :done
    sget-object v2, LCarMoreProjectionRecovery;->cmPhoneExit:Ljava/util/concurrent/atomic/AtomicReference;
    invoke-virtual {v2}, Ljava/util/concurrent/atomic/AtomicReference;->get()Ljava/lang/Object;
    move-result-object v1
    if-ne v1, p0, :done
    const/4 v1, 0x5
    if-ne v0, v1, :original
    const-string v0, "phone sent MD_EXIT"
    invoke-static {v0}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    invoke-static {}, LCarMoreProjectionRecovery;->cmStopWireless()V
    goto :release
    :original
    invoke-static {}, LCarMoreProjectionRecovery;->phoneExited()V
    :release
    const/4 v0, 0x0
    invoke-virtual {v2, p0, v0}, Ljava/util/concurrent/atomic/AtomicReference;->compareAndSet(Ljava/lang/Object;Ljava/lang/Object;)Z
    :done
    return-void
.end method
"""


def patch(root: Path) -> set:
    edits = {'v00': manager, 'wk2': channel, 'x00': reader, 'mv': handler,
             'nv': packet, REC: recovery}
    for name, edit in edits.items():
        path = root / (name + '.smali')
        path.write_text(edit(path.read_text()))
    return {name + '.smali' for name in edits}
