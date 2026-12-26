.class public final Lcom/carmore/p1/Legacy;
.super Ljava/lang/Object;

# Must be called from the CarLife waiting page. No switching a live projection.
.method public static idle()Z
    .locals 2
    invoke-static {}, LCarMoreProjectionRecovery;->isCleaning()Z
    move-result v0
    if-nez v0, :busy
    invoke-static {}, LCarMoreProjectionRecovery;->cmPhoneExitPending()Z
    move-result v0
    if-nez v0, :busy
    invoke-static {}, Lr00;->a()Lr00;
    move-result-object v0
    iget-boolean v1, v0, Lr00;->i:Z
    if-nez v1, :busy
    iget-boolean v1, v0, Lr00;->h:Z
    if-nez v1, :busy
    invoke-static {}, Lo;->j()Lo;
    move-result-object v0
    iget-object v0, v0, Lo;->f:Landroid/hardware/usb/UsbDeviceConnection;
    if-nez v0, :busy
    const/4 v0, 0x1
    return v0
    :busy
    const/4 v0, 0x0
    return v0
.end method

.method public static prepare()Z
    .locals 1
    invoke-static {}, Lv00;->a()Lv00;
    move-result-object v0
    invoke-virtual {v0}, Lv00;->p1Prepare()Z
    move-result v0
    return v0
.end method

.method public static hotspotBusy()Z
    .locals 1
    invoke-static {}, LCarMoreAndroidHotspot;->p1Busy()Z
    move-result v0
    return v0
.end method

.method public static paused()Z
    .locals 1
    invoke-static {}, Lcom/carmore/carlife/WirelessExit;->held()Z
    move-result v0
    return v0
.end method

.method public static offer(Ljava/lang/String;)J
    .locals 2
    invoke-static {p0}, Lcom/carmore/carlife/WirelessExit;->offer(Ljava/lang/String;)Z
    move-result v0
    if-eqz v0, :busy
    invoke-static {}, Lcom/carmore/carlife/WirelessExit;->requestId()J
    move-result-wide v0
    return-wide v0
    :busy
    const-wide/16 v0, 0
    return-wide v0
.end method

.method public static confirm(J)Z
    .locals 2
    const-wide/16 v0, 0x0
    cmp-long v0, p0, v0
    if-lez v0, :no
    invoke-static {p0, p1}, Lcom/carmore/carlife/WirelessExit;->press(J)I
    move-result v0
    const/4 v1, 0x4
    if-ne v0, v1, :no
    invoke-static {}, Lcom/carmore/carlife/WirelessExit;->held()Z
    move-result v0
    if-nez v0, :no
    const/4 v0, 0x1
    return v0
    :no
    const/4 v0, 0x0
    return v0
.end method

.method public static dial(Ljava/lang/String;)Z
    .locals 2
    invoke-static {}, Lv00;->a()Lv00;
    move-result-object v0
    const/4 v1, 0x0
    invoke-virtual {v0, v1, p0}, Lv00;->beginWifiProjection(Lvk2;Ljava/lang/String;)V
    invoke-static {}, Lr00;->a()Lr00;
    move-result-object v1
    iget-boolean v0, v1, Lr00;->h:Z
    if-nez v0, :ok
    iget-boolean v0, v1, Lr00;->i:Z
    :ok
    return v0
.end method

.method public static restore(Z)V
    .locals 2
    sget v0, Lv00;->p:I
    const/4 v1, 0x5
    if-ne v0, v1, :done
    if-eqz p0, :waiting
    # End this P1 attempt through the standard loss path. cmLeave() would
    # persist a manual UsbCycle.stop(5), blocking the former wired listener.
    invoke-static {}, Lr00;->a()Lr00;
    move-result-object v0
    iget-boolean v1, v0, Lr00;->i:Z
    if-nez v1, :disconnect_p1
    iget-boolean v1, v0, Lr00;->h:Z
    if-eqz v1, :done
    :disconnect_p1
    invoke-virtual {v0}, Lr00;->c()V
    sget-object v0, Lcom/baidu/carlifevehicle/CarlifeActivity;->P1:Lcom/baidu/carlifevehicle/CarlifeActivity;
    if-eqz v0, :done
    invoke-static {v0}, LCarMoreProjectionRecovery;->disconnected(Lcom/baidu/carlifevehicle/CarlifeActivity;)V
    return-void
    :waiting
    invoke-static {}, Lcom/carmore/p1/Legacy;->idle()Z
    move-result v0
    if-eqz v0, :done
    invoke-static {}, Lcom/carmore/carlife/WirelessExit;->switchAway()V
    invoke-static {}, Lcom/carmore/p1/Manual;->preferred()Z
    move-result v0
    if-nez v0, :done
    invoke-static {}, Lac1;->K()I
    move-result v0
    if-nez v0, :wireless
    invoke-static {}, Lv00;->a()Lv00;
    move-result-object v0
    const/4 v1, 0x0
    invoke-virtual {v0, v1}, Lv00;->k(I)V
    return-void
    :wireless
    const/4 v0, 0x1
    invoke-static {v0}, LCarMoreProjectionRecovery;->deferModeSwitch(I)Z
    move-result v0
    if-nez v0, :done
    invoke-static {}, Lwk2;->c()Lwk2;
    move-result-object v0
    invoke-virtual {v0}, Lwk2;->carMoreArmListener()V
    :done
    return-void
.end method

.method public static log(Ljava/lang/String;)V
    .locals 0
    invoke-static {p0}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    return-void
.end method

.method public static host()Landroid/app/Activity;
    .locals 1
    sget-object v0, Llg;->q1:Lcom/baidu/carlifevehicle/CarlifeActivity;
    return-object v0
.end method

# Return via the same path as Settings Back. Repaint a cached main fragment too.
.method public static home()V
    .locals 3
    sget-object v0, Llg;->q1:Lcom/baidu/carlifevehicle/CarlifeActivity;
    if-eqz v0, :done
    # Stop only idle old listeners before showing the picker. Never
    # uninitialize USB or initiate any P2P request on a preference change.
    invoke-static {}, Lv00;->a()Lv00;
    move-result-object v1
    monitor-enter v1
    :try_start_idle
    invoke-static {}, Lcom/carmore/p1/Legacy;->idle()Z
    move-result v2
    if-eqz v2, :busy
    invoke-static {}, Lwk2;->c()Lwk2;
    move-result-object v2
    invoke-virtual {v2}, Lwk2;->j()V
    invoke-static {}, Ln;->a()Ln;
    move-result-object v2
    invoke-virtual {v2}, Ln;->e()V
    :try_end_idle
    .catchall {:try_start_idle .. :try_end_idle} :error
    monitor-exit v1
    goto :page
    :busy
    monitor-exit v1
    return-void
    :error
    move-exception v2
    monitor-exit v1
    throw v2
    :page
    sget-object v1, Llg;->r1:Lr5;
    if-eqz v1, :navigate
    iget-object v1, v1, Lr5;->X:Ljava/lang/Object;
    instance-of v1, v1, Lac1;
    if-nez v1, :refresh
    :navigate
    invoke-virtual {v0}, Lcom/baidu/carlifevehicle/CarlifeActivity;->w()V
    :refresh
    sget-object v0, Lac1;->J1:Lac1;
    if-eqz v0, :done
    iget-object v1, v0, Llg;->o1:Landroid/view/View;
    if-eqz v1, :done
    const/4 v1, 0x0
    const/4 v2, 0x1
    invoke-virtual {v0, v1, v2}, Lac1;->J(IZ)V
    :done
    return-void
.end method

.method public static readLogs(Ljava/lang/Runnable;)V
    .locals 0
    invoke-static {p0}, LCarMoreDiagnostics;->p1ReadLogs(Ljava/lang/Runnable;)V
    return-void
.end method

# Only reached after an explicit positive offer ID has been accepted and the
# same phone has claimed the current one-shot P1 grant. The original wireless
# selection releases manualStop in RAM. UsbExit keeps USB blocked until video.
.method public static resumeApproved()I
    .locals 2
    invoke-static {}, Lcom/carmore/carlife/WirelessExit;->managed()Z
    move-result v0
    if-eqz v0, :no
    invoke-static {}, Lcom/carmore/carlife/WirelessExit;->mayFinish()Z
    move-result v0
    if-eqz v0, :no
    invoke-static {}, Lcom/carmore/carlife/WirelessExit;->held()Z
    move-result v0
    if-nez v0, :no
    invoke-static {}, LCarMoreProjectionRecovery;->cmPhoneExitPending()Z
    move-result v0
    if-nez v0, :no
    invoke-static {}, Lcom/carmore/carlife/UsbCycle;->manualStop()Z
    move-result v1
    const/4 v0, 0x1
    invoke-static {v0}, LCarMoreProjectionRecovery;->cmChooseTransport(I)V
    invoke-static {}, Lcom/carmore/carlife/UsbCycle;->manualStop()Z
    move-result v0
    if-nez v0, :no
    invoke-static {}, Lcom/carmore/carlife/WirelessExit;->mayFinish()Z
    move-result v0
    if-eqz v0, :no
    add-int/lit8 v0, v1, 0x1
    return v0
    :no
    const/4 v0, 0x0
    return v0
.end method

.method public static ready(Ljava/util/concurrent/CountDownLatch;)Z
    .locals 1
    invoke-static {}, Lv00;->a()Lv00;
    move-result-object v0
    iget-object v0, v0, Lv00;->activeSocketAttempt:Ljava/util/concurrent/CountDownLatch;
    if-ne v0, p0, :no
    invoke-static {}, Lr00;->a()Lr00;
    move-result-object v0
    iget-boolean v0, v0, Lr00;->i:Z
    return v0
    :no
    const/4 v0, 0x0
    return v0
.end method

.method public static request142()J
    .locals 2
    invoke-static {}, Lcom/carmore/carlife/WirelessExit;->requestId()J
    move-result-wide v0
    return-wide v0
.end method

# Called on the main thread. Use the original, short-lived request id and
# listener identity. A stale callback can neither restart nor replace a listener.
.method public static approve142(JLjava/lang/Object;)Z
    .locals 3
    invoke-static {}, Lcom/carmore/p1/Legacy;->idle()Z
    move-result v0
    if-eqz v0, :no
    invoke-static {}, Lcom/carmore/p1/Manual;->active()Z
    move-result v0
    if-nez v0, :no
    invoke-static {}, Lcom/carmore/p1/Manual;->preferred()Z
    move-result v0
    if-nez v0, :no
    invoke-static {}, Lac1;->K()I
    move-result v0
    const/4 v1, 0x1
    if-ne v0, v1, :no
    sget v0, Lv00;->p:I
    const/4 v1, 0x5
    if-ne v0, v1, :no
    instance-of v0, p2, Lvk2;
    if-eqz v0, :no
    check-cast p2, Lvk2;
    iget-boolean v0, p2, Lvk2;->c:Z
    if-eqz v0, :no
    invoke-static {}, Lwk2;->c()Lwk2;
    move-result-object v2
    iget-object v0, v2, Lwk2;->e:Ljava/lang/Object;
    if-ne v0, p2, :no
    invoke-static {p0,p1}, Lcom/carmore/p1/Legacy;->confirm(J)Z
    move-result v0
    if-eqz v0, :no
    const/4 v1, 0x1
    invoke-static {v1}, LCarMoreProjectionRecovery;->cmChooseTransport(I)V
    invoke-static {v1}, LCarMoreProjectionRecovery;->deferModeSwitch(I)Z
    move-result v0
    if-nez v0, :fail
    invoke-static {}, LCarMoreProjectionRecovery;->canAcceptLink()Z
    move-result v0
    if-eqz v0, :fail
    invoke-static {v2}, LCarMoreProjectionRecovery;->cmDispatchWireless(Lwk2;)V
    invoke-static {}, Lcom/carmore/carlife/WirelessPrompt;->request()V
    const/4 v0, 0x1
    return v0
    :fail
    invoke-static {}, Lcom/carmore/carlife/WirelessExit;->failed()Z
    invoke-static {}, Lcom/carmore/carlife/WirelessPrompt;->request()V
    :no
    const/4 v0, 0x0
    return v0
.end method
