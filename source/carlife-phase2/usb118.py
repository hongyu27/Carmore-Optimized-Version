"""CarLife 118. Apply only to the pinned 116 classes after the stage 2 changes."""
from pathlib import Path

ACT = 'com/baidu/carlifevehicle/CarlifeActivity'
REC = 'CarMoreProjectionRecovery'
USB = 'CarMoreAoaStartup'
GATE = 'Lcom/carmore/carlife/UsbCycle;'


def once(text, needle, replacement):
    count = text.count(needle)
    if count != 1:
        raise ValueError(f'Expected one 116 anchor, found {count}: {needle[:90]}')
    return text.replace(needle, replacement, 1)


# All disconnects use the existing serialized cleanup executor. The USB scan thread
# cannot close shared resources or restart itself after losing its own connection.
_LOST = """
.method public final cmLost(Lk;)V
    .locals 3
    invoke-static {}, Lr00;->a()Lr00;
    move-result-object v0
    monitor-enter v0
    :try_start_cm
    iget-object v1, p0, Ln;->b:Lk;
    if-ne v1, p1, :skip
    iget-boolean v1, p1, Lk;->d:Z
    if-eqz v1, :skip
    sget v1, Lv00;->p:I
    const/4 v2, 0x2
    if-ne v1, v2, :skip
    iget-boolean v1, v0, Lr00;->h:Z
    if-nez v1, :reset
    iget-boolean v1, v0, Lr00;->i:Z
    if-nez v1, :reset
    # A failed partial socket setup clears both flags without releasing AOA.
    # Queue the same cleanup as a full loss, unless it is already on its way.
    invoke-static {}, LCarMoreProjectionRecovery;->canAcceptLink()Z
    move-result v1
    if-eqz v1, :skip
    invoke-static {}, Lo;->j()Lo;
    move-result-object v1
    iget-object v1, v1, Lo;->f:Landroid/hardware/usb/UsbDeviceConnection;
    if-eqz v1, :skip
    const/4 v1, 0x1
    invoke-static {v1}, LCarMoreProjectionRecovery;->willDisconnect(Z)V
    const-string v1, "USB incomplete channel setup; release pending"
    invoke-static {v1}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    const/16 v1, 0x3ea
    invoke-static {v1}, Lui1;->a(I)V
    goto :skip
    :reset
    const-string v1, "USB monitor lost current link"
    invoke-static {v1}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    invoke-virtual {v0}, Lr00;->c()V
    :skip
    monitor-exit v0
    :try_end_cm
    .catchall {:try_start_cm .. :try_end_cm} :failed
    return-void
    :failed
    move-exception v1
    monitor-exit v0
    throw v1
.end method
"""


def _scanner(s):
    # Lk also handles video. Touch only the AOA branch.
    anchor = '    iput-boolean v7, v1, Lk;->d:Z'
    s = once(s, anchor, """    iget-object v9, v0, Ln;->b:Lk;
    if-ne v9, v1, :cond_297
""" + anchor)
    anchor = '    iget-boolean v11, v11, Lr00;->i:Z\n    :try_end_19e'
    s = once(s, anchor, """    iget-boolean v12, v11, Lr00;->h:Z
    iget-boolean v11, v11, Lr00;->i:Z
    if-nez v11, :cm_up
    if-eqz v12, :cond_217
    :cm_up
    :try_end_19e""")
    first = '    :cond_222\n    :try_start_222'
    end = '    :cond_246\n'
    old = s[s.index(first):s.index(end)]
    if not all(x in old for x in ('Ln;->f()', 'Ln;->g()', 'Lo;->v()', 'Lr00;->c()')):
        raise ValueError('Wrong AOA monitor')
    s = once(s, old, """    :cond_222
    :try_start_229
    invoke-virtual {v0, v1}, Ln;->cmLost(Lk;)V
    goto/16 :goto_297

""")
    sleep = '    invoke-static {v12, v13}, Ljava/lang/Thread;->sleep(J)V'
    if s.count(sleep) != 2 or s.index(sleep) < s.index(':pswitch_110'):
        raise ValueError('Wrong monitor waits')
    return s.replace(sleep, '    invoke-static {v12, v13}, LCarMoreAoaStartup;->waitForChange(J)V')


def _manager(s):
    for slot in 'defghi':
        s = once(s, f'.field public {slot}:Lm;', f'.field public volatile {slot}:Lm;')
    anchor = '    :try_start_8\n    iget-object v0, p0, Ln;->b:Lk;'
    s = once(s, anchor, """    :try_start_8
    invoke-static {}, LCarMoreProjectionRecovery;->canAcceptLink()Z
    move-result v0
    if-eqz v0, :cm_ignore
    invoke-static {}, @gate->held()Z
    move-result v0
    if-nez v0, :cm_ignore
    iget-object v0, p0, Ln;->b:Lk;""")
    anchor = '    :try_end_19\n    .catch Ljava/lang/Exception; {:try_start_8'
    return once(s, anchor, '    :cm_ignore\n'+anchor) + _LOST


def _cleanup(s):
    # mode 2 used to skip v00.i() and assume that k would do the work.
    # Only stop the wired transport here, not the Wi-Fi listener.
    anchor = '.method public run()V\n    .registers 4'
    s = once(s, anchor, anchor.replace('.registers 4', '.registers 7'))
    anchor = """    if-eq v0, v1, :cond_2e

    .line 201
    invoke-static {}, Lv00;->i()V"""
    s = once(s, anchor, """    if-ne v0, v1, :cm_wireless
    sget v0, Lv00;->p:I
    if-ne v0, v1, :cond_2e
    invoke-static {}, Ln;->a()Ln;
    move-result-object v0
    iget-object v2, v0, Ln;->b:Lk;
    invoke-virtual {v0}, Ln;->e()V
    # Give a final in-flight publish a chance to finish on this worker.
    # No UI wait, no manager lock held and a hard bound even on old devices.
    if-eqz v2, :cm_closed
    const-wide/16 v3, 0x1f4
    :cm_join
    invoke-virtual {v2, v3, v4}, Ljava/lang/Thread;->join(J)V
    :cm_join_end
    .catch Ljava/lang/InterruptedException; {:cm_join .. :cm_join_end} :cm_interrupted
    goto :cm_closed
    :cm_interrupted
    move-exception v2
    invoke-static {}, Ljava/lang/Thread;->currentThread()Ljava/lang/Thread;
    move-result-object v2
    invoke-virtual {v2}, Ljava/lang/Thread;->interrupt()V
    :cm_closed
    invoke-virtual {v0}, Ln;->h()V
    const-string v0, "USB cleanup finished"
    invoke-static {v0}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    goto :cond_2e
    :cm_wireless
    invoke-static {}, Lv00;->i()V""")
    anchor = '    :cond_1c\n    iget v0, p0, LCarMoreProjectionRecovery$Cleanup;->mode:I'
    return once(s, anchor, """    :cond_1c
    invoke-static {}, @gate->held()Z
    move-result v0
    if-nez v0, :cond_2f
    iget v0, p0, LCarMoreProjectionRecovery$Cleanup;->mode:I""")


_RECOVERY = """
.method public static cmRestoreAllowed()Z
    .locals 3
    invoke-static {}, @gate->held()Z
    move-result v0
    if-nez v0, :no
    sget v0, Lv00;->p:I
    const/4 v1, 0x2
    if-ne v0, v1, :yes
    sget-boolean v0, LCarMoreProjectionRecovery;->cleaning:Z
    if-nez v0, :no
    sget-boolean v0, LCarMoreProjectionRecovery;->pendingLoss:Z
    if-nez v0, :no
    invoke-static {}, Landroid/os/SystemClock;->elapsedRealtime()J
    move-result-wide v1
    invoke-static {v1, v2}, @gate->canScan(J)Z
    move-result v0
    return v0
    :yes
    const/4 v0, 0x1
    return v0
    :no
    const/4 v0, 0x0
    return v0
.end method

.method public static cmLeave()V
    .locals 3
    invoke-static {}, Lr00;->a()Lr00;
    move-result-object v0
    iget-boolean v1, v0, Lr00;->i:Z
    if-nez v1, :active
    iget-boolean v1, v0, Lr00;->h:Z
    if-eqz v1, :done
    :active
    sget v1, Lv00;->p:I
    invoke-static {v1}, @gate->stop(I)V
    invoke-static {}, LCarMoreProjectionRecovery;->cancel()V
    const-string v1, "user ended projection; automatic reconnect paused"
    invoke-static {v1}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    invoke-virtual {v0}, Lr00;->c()V
    # Begin teardown even when RETURN_HOME immediately destroys the receiver.
    # disconnected already ignores the later handler event during cleanup.
    sget-object v2, Lcom/baidu/carlifevehicle/CarlifeActivity;->P1:Lcom/baidu/carlifevehicle/CarlifeActivity;
    if-eqz v2, :done
    invoke-static {v2}, LCarMoreProjectionRecovery;->disconnected(Lcom/baidu/carlifevehicle/CarlifeActivity;)V
    :done
    return-void
.end method
"""


def _recovery(s):
    anchor = """    invoke-static {v6, v1}, LCarMoreRetryPolicy;->linkDelay(II)J

    move-result-wide v8"""
    # v10/v11 are the original elapsedRealtime() snapshot for this loss.
    s = once(s, anchor, anchor+"""
    invoke-static {v6, v10, v11, v8, v9}, @gate->loss(IJJ)J
    move-result-wide v8
    invoke-static {}, @gate->exhausted()Z
    move-result v0
    if-eqz v0, :cm_delay_ready
    const-string v0, "USB short links repeated; waiting for replug or user retry"
    invoke-static {v0}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    const-string v0, "连接不稳定，点「有线重连」重试"
    const/4 v1, 0x1
    invoke-static {p0, v0, v1}, Landroid/widget/Toast;->makeText(Landroid/content/Context;Ljava/lang/CharSequence;I)Landroid/widget/Toast;
    move-result-object v0
    invoke-virtual {v0}, Landroid/widget/Toast;->show()V
    :cm_delay_ready""")
    anchor = '    sput-boolean v3, Lcom/baidu/carlifevehicle/CarlifeActivity;->O1:Z'
    s = once(s, anchor, """    invoke-static {}, @gate->held()Z
    move-result v4
    if-eqz v4, :cm_auto
    sput-boolean v2, Lcom/baidu/carlifevehicle/CarlifeActivity;->O1:Z
    iget-object v3, p0, Lcom/baidu/carlifevehicle/CarlifeActivity;->X0:Lmv;
    iget-object v4, p0, Lcom/baidu/carlifevehicle/CarlifeActivity;->Z0:Lkv;
    invoke-virtual {v3, v4}, Landroid/os/Handler;->removeCallbacks(Ljava/lang/Runnable;)V
    goto :cond_9e
    :cm_auto
""" + anchor)
    return s + _RECOVERY

def _client(s):
    anchor = '    const-string v3, "com.baidu.carlifevehicle.connect.USB_PERMISSION"'
    return once(s, anchor, """    const-string v3, "android.hardware.usb.action.USB_DEVICE_ATTACHED"
    invoke-virtual {v2, v3}, Landroid/content/IntentFilter;->addAction(Ljava/lang/String;)V
    const-string v3, "android.hardware.usb.action.USB_DEVICE_DETACHED"
    invoke-virtual {v2, v3}, Landroid/content/IntentFilter;->addAction(Ljava/lang/String;)V
""" + anchor)


# The event receiver and the scanner are independent. Do not mutate nextProbeAt
# (owned by the scanner) on the receiver thread. Validate the current enumeration
# before accepting a possibly delayed ATTACHED intent as a real replug.
_ATTACH = """
.method private static cmAttach(Landroid/hardware/usb/UsbDevice;)V
    .locals 5
    sget v0, Lv00;->p:I
    const/4 v1, 0x2
    if-ne v0, v1, :done
    invoke-static {}, Lo;->j()Lo;
    move-result-object v0
    iget-object v0, v0, Lo;->b:Landroid/hardware/usb/UsbManager;
    if-eqz v0, :done
    :try_attach
    invoke-virtual {p0}, Landroid/hardware/usb/UsbDevice;->getDeviceName()Ljava/lang/String;
    move-result-object v1
    invoke-virtual {v0}, Landroid/hardware/usb/UsbManager;->getDeviceList()Ljava/util/HashMap;
    move-result-object v4
    invoke-virtual {v4, v1}, Ljava/util/HashMap;->get(Ljava/lang/Object;)Ljava/lang/Object;
    move-result-object v0
    check-cast v0, Landroid/hardware/usb/UsbDevice;
    if-eqz v0, :done
    invoke-virtual {p0}, Landroid/hardware/usb/UsbDevice;->getVendorId()I
    move-result v2
    invoke-virtual {v0}, Landroid/hardware/usb/UsbDevice;->getVendorId()I
    move-result v3
    if-ne v2, v3, :done
    invoke-virtual {p0}, Landroid/hardware/usb/UsbDevice;->getProductId()I
    move-result v2
    invoke-virtual {v0}, Landroid/hardware/usb/UsbDevice;->getProductId()I
    move-result v3
    if-ne v2, v3, :done
    invoke-static {v1, v4}, @gate->attach(Ljava/lang/String;Ljava/util/Map;)Z
    move-result v0
    if-eqz v0, :wake
    const-string v0, "USB replug after user exit"
    invoke-static {v0}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    invoke-static {}, Lv00;->a()Lv00;
    move-result-object v0
    const/4 v1, 0x0
    invoke-virtual {v0, v1}, Lv00;->k(I)V
    goto :done
    :wake
    invoke-static {}, Lr00;->a()Lr00;
    move-result-object v0
    iget-boolean v1, v0, Lr00;->h:Z
    if-nez v1, :done
    iget-boolean v1, v0, Lr00;->i:Z
    if-nez v1, :done
    invoke-static {}, Ln;->a()Ln;
    move-result-object v0
    invoke-virtual {v0}, Ln;->c()V
    :end_attach
    .catch Ljava/lang/RuntimeException; {:try_attach .. :end_attach} :unavailable
    :done
    return-void
    :unavailable
    move-exception v0
    invoke-static {}, LCarMoreAoaStartup;->signalChange()V
    return-void
.end method
"""


def _usb(s):
    anchor = """    :cond_7
    invoke-static {}, Ln;->a()Ln;"""
    s = once(s, anchor, """    :cond_7
    invoke-static {}, Landroid/os/SystemClock;->elapsedRealtime()J
    move-result-wide v0
    invoke-static {v0, v1}, @gate->canScan(J)Z
    move-result v0
    if-eqz v0, :cond_24
    invoke-static {}, Ln;->a()Ln;""")
    anchor = '    iput-object p5, p0, Lo;->f:Landroid/hardware/usb/UsbDeviceConnection;'
    s = once(s, anchor, """    invoke-virtual {p1}, Landroid/hardware/usb/UsbDevice;->getDeviceName()Ljava/lang/String;
    move-result-object v6
    invoke-static {}, Landroid/os/SystemClock;->elapsedRealtime()J
    move-result-wide v7
    invoke-static {v6, v7, v8}, @gate->opened(Ljava/lang/String;J)V
""" + anchor)
    anchor = """    :try_start_42
    invoke-static {}, LCarMoreAoaStartup;->signalChange()V
    :try_end_45"""
    s = once(s, anchor, """    :try_start_42
    invoke-virtual {v1}, Landroid/hardware/usb/UsbDevice;->getDeviceName()Ljava/lang/String;
    move-result-object v3
    invoke-static {v3}, @gate->detached(Ljava/lang/String;)Z
    move-result v3
    if-eqz v3, :cm_signal
    const-string v3, "USB active accessory removed"
    invoke-static {v3}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    :cm_signal
    invoke-static {}, LCarMoreAoaStartup;->signalChange()V
    :try_end_45""")
    attach = '    invoke-static {%s}, LCarMoreAoaStartup;->cmAttach(Landroid/hardware/usb/UsbDevice;)V'
    guard = """
    invoke-static {}, @gate->held()Z
    move-result %s
    if-eqz %s, :cm_allow_attach
    return-void
    :cm_allow_attach
"""
    anchor = '    :cond_b3\n    invoke-static {}, LCarMoreAoaStartup;->signalChange()V'
    s = once(s, anchor, anchor+'\n'+(attach % 'v1')+(guard % ('v2','v2')))
    anchor = '    :cond_13\n    invoke-static {}, Lr00;->a()Lr00;'
    return once(s, anchor, '    :cond_13\n'+(attach % 'p0')+(guard % ('v0','v0'))+
                '    invoke-static {}, Lr00;->a()Lr00;') + _ATTACH


def _activity(s):
    # Only confirmed exit or the explicit back-to-connection action. Do not
    # touch Home, onPause, settings Back or return-to-phone-card navigation.
    anchor = '    invoke-static {}, LCarMoreProjectionRecovery;->cancel()V'
    s = once(s, anchor, '    invoke-static {}, LCarMoreProjectionRecovery;->cmLeave()V\n'+anchor)
    anchor = '    if-eq v0, v1, :cond_5f\n\n    .line 54'
    s = once(s, anchor, """    if-eq v0, v1, :cond_5f
    instance-of v3, v1, Lnb2;
    if-eqz v3, :cm_normal_back
    invoke-static {}, LCarMoreProjectionRecovery;->cmLeave()V
    iget-object v3, p0, Lcom/baidu/carlifevehicle/CarlifeActivity;->B1:Lr5;
    iget-object v3, v3, Lr5;->X:Ljava/lang/Object;
    if-ne v3, v0, :cm_normal_back
    return-void
    :cm_normal_back

    .line 54""")
    anchor = '    sput-object p0, Lcom/baidu/carlifevehicle/CarlifeActivity;->P1:Lcom/baidu/carlifevehicle/CarlifeActivity;'
    return once(s, anchor, anchor+"""
    if-nez p1, :cm_recreated
    invoke-static {}, @gate->user()V
    :cm_recreated""")


def _connection_page(s):
    anchor = '    invoke-virtual {p2, v4}, Lv00;->k(I)V'
    s = once(s, anchor, """    invoke-static {}, LCarMoreProjectionRecovery;->cmRestoreAllowed()Z
    move-result v6
    if-eqz v6, :cm_restored
""" + anchor + '\n    :cm_restored')
    anchor = '    invoke-virtual {p2, p1}, Lv00;->k(I)V'
    s = once(s, anchor, '    invoke-static {}, @gate->user()V\n'+anchor)
    anchor = '    invoke-virtual {p0}, Lac1;->N()V'
    s = once(s, anchor, """    invoke-static {}, @gate->held()Z
    move-result v0
    if-eqz v0, :cm_regular_retry
    invoke-static {}, Lac1;->K()I
    move-result v0
    const/4 v1, 0x0
    invoke-virtual {p0, v0, v1}, Lac1;->J(IZ)V
    return-void
    :cm_regular_retry
""" + anchor)
    anchor = '.method public final N()V\n    .registers 4'
    return once(s, anchor, anchor+"""
    invoke-static {}, LCarMoreProjectionRecovery;->cmRestoreAllowed()Z
    move-result v0
    if-nez v0, :cm_retry
    return-void
    :cm_retry""")


def patch(root: Path) -> set:
    changes = {ACT: _activity, 'ac1': _connection_page, 'r00': _client,
               'k': _scanner, 'n': _manager, REC: _recovery,
               REC+'$Cleanup': _cleanup, USB: _usb}
    edits = {}
    for name, edit in changes.items():
        path = root / (name+'.smali')
        edits[path] = edit(path.read_text()).replace('@gate',GATE)
    for path, body in edits.items():
        path.write_text(body)
    return {name+'.smali' for name in changes}
