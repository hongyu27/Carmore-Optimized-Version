"""U006, E7. Route manual stops separately from leaving the idle phone selector."""
from pathlib import Path
from usb118 import ACT, REC, once

EXIT = 'Lcom/carmore/carlife/WirelessExit;'
PROMPT = 'Lcom/carmore/carlife/WirelessPrompt;'
DIALER = EXIT[:-1] + '$Dialer;'
CTX = 'Landroid/content/Context;'

# Only the view/status cases which can revive UI from the previous projection.
# Leave disconnect, MD_EXIT, desktop and all media traffic alone.
WIRED_STATUS = ((0x3eb, '916'), (0x3ec, '8a9'), (0x7d4, '7df'),
                (0x7d5, '77c'), (0x7d6, '6aa'), (0x1001b, '318'), (0x1001c, '305'))


def edit(s, signature, change):
    start = s.index(signature)
    end = s.index('.end method', start)
    return s[:start] + change(s[start:end]) + s[end:]


def activity(s):
    fresh = '    invoke-static {p0}, Lcom/carmore/carlife/UsbExit;->fresh(Landroid/app/Activity;)V'
    s = once(s, fresh, fresh + '\n    invoke-static {p0}, @exit->restore(@ctx)V')
    # The phone may drop the sockets before the driver confirms. Remember the
    # origin of this dialog, without keeping an Activity or a dialog alive.
    s = once(s, '# instance fields', '# instance fields\n.field public cmUsbDialog:Z')
    dialog = expand('    invoke-direct {v0, p0}, Lwv;-><init>(@act)V')
    s = once(s, dialog, dialog + """
    sget v1, Lv00;->p:I
    const/4 v2, 0x2
    if-ne v1, v2, :cm_idle_dialog
    invoke-static {p0}, @rec->cmHasProjection(@act)Z
    move-result v1
    goto :cm_save_dialog
    :cm_idle_dialog
    const/4 v1, 0x0
    :cm_save_dialog
    iput-boolean v1, p0, @act->cmUsbDialog:Z""")
    # An exit from the idle connection page must still reach the phone selector.
    leave = '    invoke-static {}, @rec->cmLeave()V'
    s = edit(s, '.method public final p()V', lambda m: once(m, expand(leave), """
    sget-object v0, @act->P1:@act
    if-eq v0, p0, :cm_current_exit
    return-void
    :cm_current_exit
    invoke-static {p0}, @rec->cmExitProjection(@act)Z
    move-result v0
    if-eqz v0, :cm_original_exit
    sget v0, Lv00;->p:I
    const/4 v1, 0x2
    if-ne v0, v1, :cm_hotspot_exit
    invoke-static {}, @rec->cmStopWired()V
    return-void
    :cm_hotspot_exit
    invoke-static {}, @rec->cmStopWireless()V
    return-void
    :cm_original_exit
""" + leave))
    return edit(s, '.method public final z()V', lambda m: once(m, expand(leave), """
    sget v3, Lv00;->p:I
    const/4 v4, 0x5
    if-ne v3, v4, :cm_other_back
    invoke-static {}, @rec->cmStopWireless()V
    goto :cm_check_page
    :cm_other_back
    const/4 v4, 0x2
    if-ne v3, v4, :cm_original_back
    invoke-static {}, @rec->cmStopWired()V
    goto :cm_check_page
    :cm_original_back
""" + leave + """
    :cm_check_page"""))


def service(s):
    anchor = '    sput-object v0, Lqn;->d:Landroid/content/Context;'
    return once(s, anchor, anchor + '\n    invoke-static {v0}, @exit->restore(@ctx)V')


def recovery(s):
    anchor = '    sget-boolean v0, LCarMoreProjectionRecovery;->stopped:Z'
    s = edit(s, '.method public static canAcceptLink()', lambda m: once(m, anchor, """
    sget v0, Lv00;->p:I
    invoke-static {v0}, @rec->cmBlocked(I)Z
    move-result v0
    if-nez v0, :cond_e
""" + anchor))
    s = edit(s, '.method private static valid(II)', lambda m: once(m, anchor, """
    invoke-static {p0}, @rec->cmBlocked(I)Z
    move-result v0
    if-eqz v0, :cm_check_retry
    const/4 v0, 0x0
    return v0
    :cm_check_retry
""" + anchor))
    anchor = '    invoke-static {p0}, LCarMoreRetryPolicy;->disconnectedHotspot(I)Z'
    s = once(s, anchor, """    invoke-static {p0}, @exit->network(I)V
    invoke-static {}, @exit->managed()Z
    move-result v0
    if-eqz v0, :cm_ap_checked
    invoke-static {}, @prompt->request()V
    :cm_ap_checked
""" + anchor)
    # Never turn a failed manual attempt into the regular unlimited retry path.
    anchor = '    .local v6, "mode":I'
    s = edit(s, '.method public static disconnected(', lambda m: once(m, anchor, anchor+"""
    const/4 v0, 0x5
    if-ne v6, v0, :cm_normal_loss
    invoke-static {}, @exit->failed()Z
    move-result v0
    if-eqz v0, :cm_normal_loss
    sput-boolean v3, @rec->stopped:Z
    invoke-static {v6}, Lcom/carmore/carlife/UsbCycle;->stop(I)V
    :cm_normal_loss"""))
    anchor = '    const-string v4, " retryDelayMs="'
    s = once(s, anchor, """    invoke-static {v6}, @rec->cmBlocked(I)Z
    move-result v4
    if-eqz v4, :cm_delay
    const-string v4, " manualHold=true skippedDelayMs="
    goto :cm_print_delay
    :cm_delay
""" + anchor + """
    :cm_print_delay""")
    drop = '\n'.join(
        f"    {'const/16' if what < 0x8000 else 'const'} v3, {what:#x}\n"
        "    invoke-virtual {v2, v3}, Landroid/os/Handler;->removeMessages(I)V"
        for what, _ in WIRED_STATUS)
    return s + once(RECOVERY, '    @dropWiredStatus', drop)


RECOVERY = """
.method public static cmBlocked(I)Z
    .locals 1
    const/4 v0, 0x5
    if-ne p0, v0, :no
    invoke-static {}, @exit->held()Z
    move-result v0
    if-nez v0, :done
    invoke-static {}, @rec->cmPhoneExitPending()Z
    move-result v0
    :done
    return v0
    :no
    const/4 v0, 0x0
    return v0
.end method

.method public static cmExitProjection(@act)Z
    .locals 2
    sget v0, Lv00;->p:I
    const/4 v1, 0x5
    if-eq v0, v1, :check
    const/4 v1, 0x2
    if-ne v0, v1, :no
    iget-boolean v0, p0, @act->cmUsbDialog:Z
    if-eqz v0, :check
    iget-object v0, p0, @act->A1:Lwv;
    if-eqz v0, :check
    invoke-virtual {v0}, Landroid/app/Dialog;->isShowing()Z
    move-result v0
    if-nez v0, :done
    :check
    invoke-static {p0}, @rec->cmHasProjection(@act)Z
    move-result v0
    :done
    return v0
    :no
    const/4 v0, 0x0
    return v0
.end method

.method public static cmHasProjection(@act)Z
    .locals 2
    invoke-static {}, Lr00;->a()Lr00;
    move-result-object v0
    iget-boolean v1, v0, Lr00;->i:Z
    if-nez v1, :yes
    iget-boolean v1, v0, Lr00;->h:Z
    if-nez v1, :yes
    iget-object v0, p0, @act->B1:Lr5;
    if-eqz v0, :no
    iget-object v0, v0, Lr5;->X:Ljava/lang/Object;
    instance-of v0, v0, Lnb2;
    return v0
    :yes
    const/4 v0, 0x1
    return v0
    :no
    const/4 v0, 0x0
    return v0
.end method

# Confirmed USB exit stays in this Activity. The original cmEnd(false)
# remains the only owner of the pipe, device reconfiguration and cleanup.
.method public static cmStopWired()V
    .locals 4
    sget v0, Lv00;->p:I
    const/4 v1, 0x2
    if-ne v0, v1, :done
    sget-object v0, @act->P1:@act
    if-eqz v0, :done
    const/4 v2, 0x0
    sput-object v2, @rec->cmPending:@rec
    iput-boolean v2, v0, @act->cmUsbDialog:Z
    sput-boolean v2, @act->O1:Z
    invoke-static {}, @rec->cmResetPhoneExit()V
    iget-object v2, v0, @act->X0:Lmv;
    if-eqz v2, :leave
    # A loss before confirmation may already have queued the 8s fallback.
    iget-object v3, v0, @act->Z0:Lkv;
    invoke-virtual {v2, v3}, Landroid/os/Handler;->removeCallbacks(Ljava/lang/Runnable;)V
    iget-object v3, v0, @act->Y0:Lxm;
    invoke-virtual {v2, v3}, Landroid/os/Handler;->removeCallbacks(Ljava/lang/Runnable;)V
    @dropWiredStatus
    :leave
    invoke-static {}, @rec->cmLeave()V
    invoke-static {}, Lcom/carmore/carlife/UsbCycle;->userStopped()Z
    move-result v2
    if-nez v2, :held
    # EOF already released the USB handle while the dialog was open.
    # Persist consent and invalidate a pending retry without another teardown.
    invoke-static {v1}, Lcom/carmore/carlife/UsbCycle;->stop(I)V
    invoke-static {}, Lo;->j()Lo;
    move-result-object v2
    iget-object v2, v2, Lo;->d:Landroid/hardware/usb/UsbDevice;
    invoke-static {v0, v2}, Lcom/carmore/carlife/UsbExit;->pause(@ctxLandroid/hardware/usb/UsbDevice;)V
    invoke-static {}, @rec->cancel()V
    :held
    const-string v1, "USB manual exit; keep CarLife connection page"
    invoke-static {v1}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    iget-object v1, v0, @act->B1:Lr5;
    if-eqz v1, :done
    iget-object v2, v1, Lr5;->X:Ljava/lang/Object;
    instance-of v3, v2, Lnb2;
    if-eqz v3, :check_page
    # Normal disconnected() already switched pages. Only handle a remaining
    # projection fragment when an earlier loss is still being cleaned up.
    invoke-static {}, Lac1;->L()Lac1;
    move-result-object v2
    invoke-virtual {v1, v2}, Lr5;->K(Llg;)V
    :check_page
    instance-of v3, v2, Lac1;
    if-eqz v3, :done
    check-cast v2, Lac1;
    invoke-virtual {v2}, Lac1;->cmWiredWaiting()Z
    :done
    return-void
.end method

# Run only on the UI thread. EOF may already have cleared both live flags.
.method public static cmStopWireless()V
    .locals 4
    sget v0, Lv00;->p:I
    const/4 v1, 0x5
    if-ne v0, v1, :done
    invoke-static {}, Lr00;->a()Lr00;
    move-result-object v0
    const/4 v2, 0x0
    iget-boolean v3, v0, Lr00;->i:Z
    if-eqz v3, :pause
    sget-object v2, Lv00;->q:Ljava/lang/String;
    :pause
    sget-object v3, Lqn;->d:@ctx
    invoke-static {v3, v2}, @exit->pause(@ctxLjava/lang/String;)V
    invoke-static {v1}, Lcom/carmore/carlife/UsbCycle;->stop(I)V
    invoke-static {}, @rec->cancel()V
    invoke-static {}, @rec->cmResetPhoneExit()V
    sget-object v2, @act->P1:@act
    if-eqz v2, :leave
    iget-object v2, v2, @act->X0:Lmv;
    if-eqz v2, :leave
    const/16 v3, 0x3eb
    invoke-virtual {v2, v3}, Landroid/os/Handler;->removeMessages(I)V
    const/16 v3, 0x3ec
    invoke-virtual {v2, v3}, Landroid/os/Handler;->removeMessages(I)V
    const/16 v3, 0x7d4
    invoke-virtual {v2, v3}, Landroid/os/Handler;->removeMessages(I)V
    :leave
    invoke-static {}, @rec->cmLeave()V
    invoke-static {}, @prompt->request()V
    invoke-static {}, @rec->cmListenWireless()V
    :done
    return-void
.end method

# Reuse the original listener with requestHotspot=false. Do not call k() here:
# that method clears the stopped flag and arms active connection recovery.
.method public static cmListenWireless()V
    .locals 3
    invoke-static {}, @exit->held()Z
    move-result v0
    if-eqz v0, :done
    sget-boolean v0, @rec->cleaning:Z
    if-nez v0, :done
    sget-object v0, @act->P1:@act
    if-eqz v0, :done
    invoke-virtual {v0}, Landroid/app/Activity;->isFinishing()Z
    move-result v0
    if-nez v0, :done
    invoke-static {}, Lac1;->K()I
    move-result v0
    const/4 v1, 0x1
    if-ne v0, v1, :done
    invoke-static {}, Lr00;->a()Lr00;
    move-result-object v0
    iget-boolean v1, v0, Lr00;->i:Z
    if-nez v1, :done
    iget-boolean v1, v0, Lr00;->h:Z
    if-nez v1, :done
    sget v0, Lv00;->p:I
    const/4 v1, 0x5
    if-eq v0, v1, :listen
    # On process restoration the old manager defaults to USB even on the
    # saved hotspot page. Respect a real USB session and its own stop.
    invoke-static {}, Lcom/carmore/carlife/UsbCycle;->userStopped()Z
    move-result v0
    if-nez v0, :done
    invoke-static {}, Lo;->j()Lo;
    move-result-object v0
    iget-object v0, v0, Lo;->f:Landroid/hardware/usb/UsbDeviceConnection;
    if-nez v0, :done
    invoke-static {v1}, Lv00;->b(I)V
    invoke-static {}, Ln;->a()Ln;
    move-result-object v0
    invoke-virtual {v0}, Ln;->e()V
    :listen
    invoke-static {}, Lwk2;->c()Lwk2;
    move-result-object v0
    invoke-virtual {v0}, Lwk2;->carMoreHasListener()Z
    move-result v1
    if-nez v1, :done
    invoke-virtual {v0}, Lwk2;->carMoreArmListener()V
    const-string v0, "wireless manual hold; listening for requests only"
    invoke-static {v0}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    :done
    return-void
.end method

# true consumes the tap; false lets the original card update its selection
# and use the existing cleanup deferral, without a second connection owner.
.method public static cmRetryWireless()Z
    .locals 4
    invoke-static {}, Lr00;->a()Lr00;
    move-result-object v0
    iget-boolean v1, v0, Lr00;->i:Z
    if-nez v1, :ignore
    iget-boolean v1, v0, Lr00;->h:Z
    if-nez v1, :ignore
    invoke-static {}, @prompt->click()J
    move-result-wide v0
    invoke-static {v0, v1}, @exit->press(J)I
    move-result v2
    if-eqz v2, :ignore
    invoke-static {}, @rec->cmResetPhoneExit()V
    invoke-static {v2}, @prompt->tapEvent(I)Ljava/lang/String;
    move-result-object v3
    invoke-static {v3}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    invoke-static {v2}, @prompt->tapHint(I)Ljava/lang/String;
    move-result-object v2
    sget-object v0, @act->P1:@act
    if-eqz v0, :select
    const/4 v1, 0x0
    invoke-static {v0, v2, v1}, Landroid/widget/Toast;->makeText(@ctxLjava/lang/CharSequence;I)Landroid/widget/Toast;
    move-result-object v0
    invoke-virtual {v0}, Landroid/widget/Toast;->show()V
    :select
    const/4 v0, 0x0
    return v0
    :ignore
    const/4 v0, 0x1
    return v0
.end method

# A parallel connect failure normally posts only 0x3ef. Return to the saved
# hold through the existing reset and cleanup instead of leaving a grant busy.
.method public static cmFailedWireless(Lv00;Ljava/util/concurrent/CountDownLatch;)Z
    .locals 3
    const/4 v0, 0x0
    sget v1, Lv00;->p:I
    const/4 v2, 0x5
    if-ne v1, v2, :done
    invoke-static {}, @exit->managed()Z
    move-result v1
    if-eqz v1, :done
    invoke-static {}, Lr00;->a()Lr00;
    move-result-object v1
    monitor-enter v1
    :try_fail
    const/4 v0, 0x1
    iget-object v2, p0, Lv00;->activeSocketAttempt:Ljava/util/concurrent/CountDownLatch;
    if-ne p1, v2, :skip
    invoke-static {p1}, @exit->failChannels(Ljava/util/concurrent/CountDownLatch;)Ljava/lang/String;
    move-result-object v2
    if-eqz v2, :skip
    invoke-static {v2}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    invoke-virtual {v1}, Lr00;->c()V
    invoke-static {}, @prompt->request()V
    :skip
    monitor-exit v1
    :end_fail
    .catchall {:try_fail .. :end_fail} :exception
    :done
    return v0
    :exception
    move-exception v2
    monitor-exit v1
    throw v2
.end method

# A TCP connect is not a completed CarLife handshake. The existing F(II)
# checks both video dimensions. Also require this session's command reader.
.method public static cmPhoneReady(Ljava/util/concurrent/CountDownLatch;Z)V
    .locals 3
    if-eqz p0, :done
    if-eqz p1, :done
    sget v0, Lv00;->p:I
    const/4 v1, 0x5
    if-ne v0, v1, :done
    invoke-static {}, Lr00;->a()Lr00;
    move-result-object v0
    monitor-enter v0
    :try_ready
    iget-boolean v1, v0, Lr00;->i:Z
    if-eqz v1, :skip
    sget-object v1, Lv00;->o:Lv00;
    if-eqz v1, :skip
    iget-object v1, v1, Lv00;->activeSocketAttempt:Ljava/util/concurrent/CountDownLatch;
    if-ne p0, v1, :skip
    invoke-static {}, @rec->cmPhoneExitPending()Z
    move-result v1
    if-nez v1, :skip
    sget-object v1, Lqn;->d:@ctx
    sget-object v2, Lv00;->q:Ljava/lang/String;
    invoke-static {v1, v2}, @exit->connected(@ctxLjava/lang/String;)Z
    :skip
    monitor-exit v0
    :end_ready
    .catchall {:try_ready .. :end_ready} :exception
    :done
    return-void
    :exception
    move-exception v1
    monitor-exit v0
    throw v1
.end method

.method public static cmDispatchWireless(Lwk2;)V
    .locals 2
    iget-object v0, p0, Lwk2;->e:Ljava/lang/Object;
    check-cast v0, Lvk2;
    sget-object v1, @rec->recovery:Ljava/util/concurrent/ScheduledExecutorService;
    invoke-static {v1, v0}, @exit->dispatch(Ljava/util/concurrent/Executor;@dialer)V
    return-void
.end method
"""


def cleanup(s):
    anchor = '    invoke-static {}, LCarMoreProjectionRecovery;->cmFinishHome()V'
    return once(s, anchor, anchor + """
    iget v0, p0, LCarMoreProjectionRecovery$Cleanup;->mode:I
    const/4 v3, 0x5
    if-ne v0, v3, :cm_existing_cleanup
    invoke-static {}, @exit->held()Z
    move-result v0
    if-eqz v0, :cm_existing_cleanup
    invoke-static {}, @rec->cmListenWireless()V
    invoke-static {}, @prompt->request()V
    return-void
    :cm_existing_cleanup""")


def manager(s):
    # Place the stop gate before deferModeSwitch, which otherwise clears stopped.
    anchor = '    invoke-static {p1}, LCarMoreProjectionRecovery;->deferModeSwitch(I)Z'
    s = once(s, anchor, """
    const/4 v0, 0x1
    if-ne p1, v0, :cm_non_wireless
    const/4 v0, 0x5
    invoke-static {v0}, @rec->cmBlocked(I)Z
    move-result v0
    if-eqz v0, :cm_use_mode
    return-void
    :cm_non_wireless
    invoke-static {}, @exit->switchAway()V
    :cm_use_mode
""" + anchor)
    anchor = '    invoke-virtual {p1}, Lwk2;->h()V'
    s = once(s, anchor, anchor + """
    invoke-static {p1}, @rec->cmDispatchWireless(Lwk2;)V""")
    anchor = '    invoke-static {}, LCarMoreProjectionRecovery;->canAcceptLink()Z'
    # The original thread reads a shared DatagramSocket field. Retire old
    # listeners by identity, not just by the value of the stopped flag.
    s = edit(s, '.method public final declared-synchronized beginWifiProjection(',
             lambda m: once(m, anchor, """
    iget-boolean v0, p1, Lvk2;->c:Z
    if-eqz v0, :cond_37
    iget-object v0, p1, Lvk2;->d:Lwk2;
    iget-object v0, v0, Lwk2;->e:Ljava/lang/Object;
    if-ne v0, p1, :cond_37
    sget v0, Lv00;->p:I
    const/4 v1, 0x5
    if-ne v0, v1, :cond_37
    invoke-static {}, @exit->held()Z
    move-result v0
    if-eqz v0, :cm_active
    invoke-static {}, @rec->isCleaning()Z
    move-result v0
    if-nez v0, :cond_37
    invoke-static {p2}, @exit->offer(Ljava/lang/String;)Z
    move-result v0
    if-eqz v0, :cond_37
    const-string v0, "wireless request pending; waiting for confirmation"
    invoke-static {v0}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    invoke-static {}, @prompt->request()V
    goto :cond_37
    :cm_active
""" + anchor))
    anchor = '    invoke-virtual {p1, p2}, Lvk2;->allowWifiRetry(Ljava/lang/String;)Z'
    s = once(s, anchor, """    invoke-static {}, @exit->managed()Z
    move-result v2
    if-nez v2, :cm_claim
""" + anchor)
    anchor = '    sput-object p2, Lv00;->q:Ljava/lang/String;'
    s = once(s, anchor, """    :cm_claim
    invoke-static {p2}, @exit->claim(Ljava/lang/String;)Z
    move-result v2
    if-eqz v2, :cond_37
""" + anchor)
    address = '    const-string v3, "resolve server addr fail: "'
    s = once(s, address, """    const/4 v3, 0x0
    invoke-static {p0, v3}, @rec->cmFailedWireless(Lv00;Ljava/util/concurrent/CountDownLatch;)Z
    move-result v3
    if-eqz v3, :cm_existing_addr
    return-void
    :cm_existing_addr
""" + address)
    # v12/v13 are loop variables, initialized by the original instructions below.
    anchor = '    invoke-direct {p0, v9}, Lv00;->cmPublishAttempt(Ljava/util/concurrent/CountDownLatch;)V'
    s = once(s, anchor, anchor + """
    sget v12, Lv00;->p:I
    const/4 v13, 0x5
    if-ne v12, v13, :cm_skip_recording
    invoke-static {v9}, @exit->beginChannels(Ljava/util/concurrent/CountDownLatch;)V
    :cm_skip_recording""")
    # Also guard hand-entered IP and other non-discovery entry points.
    anchor = '    const/4 v1, 0x0'
    return edit(s, '.method public final e()V', lambda m: m.replace(anchor, """
    sget v1, Lv00;->p:I
    invoke-static {v1}, @rec->cmBlocked(I)Z
    move-result v1
    if-eqz v1, :cm_can_dial
    # The network may have gone away between the click and opening sockets.
    invoke-static {}, Lr00;->a()Lr00;
    move-result-object v0
    iget-boolean v1, v0, Lr00;->h:Z
    if-eqz v1, :cm_no_dial
    iget-boolean v1, v0, Lr00;->i:Z
    if-nez v1, :cm_no_dial
    invoke-virtual {v0}, Lr00;->c()V
    :cm_no_dial
    return-void
    :cm_can_dial
""" + anchor, 1))


def channel(s):
    # Existing exception handler has the latch, fixed channel label and
    # exception in v2/v3/v4. No individual worker writes a diagnostic.
    anchor = '    :goto_69\n    :try_start_69'
    return once(s, anchor, anchor + """
    invoke-static {v2, v3, v4}, @exit->channelException(Ljava/util/concurrent/CountDownLatch;Ljava/lang/String;Ljava/lang/Exception;)V""")


def waiter(s):
    anchor = '    invoke-virtual {v0}, Lv00;->h()V'
    return once(s, anchor, """    invoke-static {v0, v2}, @rec->cmFailedWireless(Lv00;Ljava/util/concurrent/CountDownLatch;)Z
    move-result v1
    if-nez v1, :cond_7d
""" + anchor)


def receiver(s):
    # Retain the original active/attempt identity checks before consuming
    # the manual grant. A late channel cannot clear a newer saved pause.
    def ready(m):
        call = '    invoke-virtual {p0, v0}, Lr00;->e(Z)V'
        return once(m, call, """    sget v0, Lv00;->p:I
    const/4 v1, 0x5
    if-ne v0, v1, :cm_ready
    invoke-static {v0}, @rec->cmBlocked(I)Z
    move-result v0
    if-nez v0, :cm_cancel_ready
    invoke-static {}, @exit->mayFinish()Z
    move-result v0
    if-nez v0, :cm_ready
    :cm_cancel_ready
    invoke-virtual {p0}, Lr00;->c()V
    goto :cond_19
    :cm_ready
    const/4 v0, 0x1
""" + call)
    return edit(s, '.method public final declared-synchronized projectionReady(', ready)


def video_packet(s):
    return once(s, '# instance fields', """# instance fields
.field public cmVideoAttempt:Ljava/util/concurrent/CountDownLatch;""")


def video_reader(s):
    anchor = '    const v5, 0x10059'
    return once(s, anchor, """    const v5, 0x10008
    if-ne v4, v5, :cm_other_command
    iget-object v5, v0, Lwk2;->cmPhoneAttempt:Ljava/util/concurrent/CountDownLatch;
    iput-object v5, v3, Lnv;->cmVideoAttempt:Ljava/util/concurrent/CountDownLatch;
    :cm_other_command
""" + anchor)


def video_reply(s):
    # These pinned cases overwrite v0 before reading it. Handle an old
    # background signal even if it arrives *after* removeMessages().
    for what, suffix in WIRED_STATUS:
        label = ':sswitch_' + suffix
        if s.count(f'{what:#x} -> {label}\n') != 1:
            raise ValueError(f'Unexpected handler for {what:#x}')
        s = once(s, '    '+label+'\n', f"""    {label}
    invoke-static {{}}, Lcom/carmore/carlife/UsbCycle;->userStopped()Z
    move-result v0
    if-eqz v0, :cm_live_{suffix}
    return-void
    :cm_live_{suffix}
""")
    start = '    :try_start_357\n    iget-object v0, v0, Lnv;->d:[B'
    s = once(s, start, """    :try_start_357
    iget-object v7, v0, Lnv;->cmVideoAttempt:Ljava/util/concurrent/CountDownLatch;
    iget-object v0, v0, Lnv;->d:[B""")
    return once(s, '    move-result v6\n    :try_end_369', """    move-result v6
    invoke-static {v7, v6}, @rec->cmPhoneReady(Ljava/util/concurrent/CountDownLatch;Z)V
    :try_end_369""")


def listener(s):
    s = once(s, '# instance fields', '.implements @dialer\n\n# instance fields')
    return s + """
.method public final dial(Ljava/lang/String;)V
    .locals 1
    invoke-static {}, Lv00;->a()Lv00;
    move-result-object v0
    invoke-virtual {v0, p0, p1}, Lv00;->beginWifiProjection(Lvk2;Ljava/lang/String;)V
    return-void
.end method
"""


def wifi(s):
    # Passive rearm must never request a hotspot, even from ConnectService.
    s = once(s, '.field public e:Ljava/lang/Object;', '.field public volatile e:Ljava/lang/Object;')
    anchor = '.method private declared-synchronized carMoreArmListener(Z)V\n    .registers 6'
    return once(s, anchor, anchor + """
    if-eqz p1, :cm_arm
    const/4 v0, 0x5
    invoke-static {v0}, @rec->cmBlocked(I)Z
    move-result v0
    if-eqz v0, :cm_arm
    return-void
    :cm_arm""")


def manual(s):
    # r60's IP-connect case is only posted by o31.onClick after its existing
    # empty, connecting and connected checks. Do not release a stopped USB scan.
    def manual_ip(m):
        location = '    :try_start_12e'
        return once(m, location, """    invoke-static {}, @exit->managed()Z
    move-result v0
    if-eqz v0, :cm_ip_original
    invoke-static {}, Lr00;->a()Lr00;
    move-result-object v0
    iget-boolean v1, v0, Lr00;->h:Z
    if-nez v1, :cm_ip_skip
    iget-boolean v1, v0, Lr00;->i:Z
    if-nez v1, :cm_ip_skip
    invoke-static {}, @rec->isCleaning()Z
    move-result v0
    if-nez v0, :cm_ip_skip
    invoke-static {v5}, @exit->typed(Ljava/lang/String;)Z
    move-result v0
    if-eqz v0, :cm_ip_skip
    const-string v0, "wireless tap action=manual target=typed"
    invoke-static {v0}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    invoke-static {}, @rec->cmResetPhoneExit()V
    invoke-static {}, @rec->cmChoose()V
    const/4 v0, 0x1
    invoke-static {v0}, @rec->deferModeSwitch(I)Z
    move-result v0
    if-eqz v0, :cm_ip_original
    :cm_ip_skip
    return-void
    :cm_ip_original
""" + location)
    return edit(s, '    :pswitch_12a\n    check-cast v5, Ljava/lang/String;', manual_ip)


def expand(s):
    return (s.replace('@act','L'+ACT+';').replace('@rec','L'+REC+';')
            .replace('@ctx',CTX).replace('@exit',EXIT).replace('@prompt',PROMPT)
            .replace('@dialer',DIALER))


def patch(root: Path) -> set:
    changes = {ACT: activity, 'com/unifiedconnect/app/AndroidRuntimeService': service,
               REC: recovery, REC+'$Cleanup': cleanup, 'v00': manager, 'r00': receiver,
               'vk2': listener, 'wk2': wifi, 'r60': manual, 's00': channel, 't00': waiter,
               'nv': video_packet, 'x00': video_reader, 'mv': video_reply}
    for name, change in changes.items():
        path = root / (name + '.smali')
        path.write_text(expand(change(path.read_text())))
    return {name + '.smali' for name in changes}
