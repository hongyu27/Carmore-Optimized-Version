# Activity-local fields and methods. This source is appended to the signed 133
# host with the name placeholders expanded by scripts/apple134.py.
.method private final p134Log(Ljava/lang/String;)V
    .locals 1
    sget-object v0, Lcom/carmore/app/CarPlayDiagnostics;->INSTANCE:Lcom/carmore/app/CarPlayDiagnostics;
    invoke-virtual {v0, p0, p1}, Lcom/carmore/app/CarPlayDiagnostics;->event(Landroid/content/Context;Ljava/lang/String;)V
    return-void
.end method

.method private final p134Allowed()Z
    .locals 1
    iget-boolean v0, p0, @H->manualDisconnect:Z
    if-nez v0, :deny
    iget-boolean v0, p0, @H->destroyRequested:Z
    if-nez v0, :deny
    iget-boolean v0, p0, @H->backgroundHold:Z
    if-nez v0, :deny
    invoke-virtual {p0}, Landroid/app/Activity;->isFinishing()Z
    move-result v0
    if-nez v0, :deny
    invoke-virtual {p0}, Landroid/app/Activity;->isDestroyed()Z
    move-result v0
    if-nez v0, :deny
    iget-object v0, p0, @H->permissionTransport:@T
    if-nez v0, :deny
    sget-object v0, Lcom/carmore/app/StartupRouter;->INSTANCE:Lcom/carmore/app/StartupRouter;
    invoke-virtual {v0, p0}, Lcom/carmore/app/StartupRouter;->androidOwnsConnection$enginehost(Landroid/content/Context;)Z
    move-result v0
    if-nez v0, :deny
    const/4 v0, 0x1
    return v0
    :deny
    const/4 v0, 0x0
    return v0
.end method

.method private final p134GrantStep()V
    .locals 2
    iget-object v0, p0, @H->activeTransport:@T
    sget-object v1, @T->H5:@T
    if-ne v0, v1, :done
    invoke-direct {p0}, @H->p134BeforeOpen()Z
    move-result v0
    if-eqz v0, :done
    iget-object v0, p0, @H->usbStep:@U
    sget-object v1, @U->J5:@U
    if-ne v0, v1, :done
    invoke-static {p0}, @G->capture(Landroid/content/Context;)@G
    move-result-object v0
    iput-object v0, p0, @H->p134Grant:@G
    :done
    return-void
.end method

# 0 = untouched, positive = retired and queued, negative = original fail UI.
.method private final p134Bringup(@F)I
    .locals 6
    iget-object v0, p0, @H->state:@S
    sget-object v1, @S->STARTING:@S
    if-ne v0, v1, :stock
    iget-object v0, p0, @H->p134Expected:@G
    if-nez v0, :spent
    iget-object v0, p0, @H->lastPhase:Ljava/lang/String;
    invoke-virtual {p1}, @F->h()Ljava/lang/String;
    move-result-object v1
    invoke-virtual {p1}, @F->j()Ljava/lang/String;
    move-result-object v2
    const/4 v3, 0x1
    iget-object v4, p0, @H->usbStep:@U
    sget-object v5, @U->J5:@U
    if-ne v4, v5, :decide
    invoke-virtual {p1}, @F->k()Lcom/carmore/shaded/fo2;
    move-result-object v4
    if-nez v4, :decide
    invoke-virtual {p1}, @F->i()Lcom/carmore/shaded/zt;
    move-result-object v4
    if-nez v4, :decide
    invoke-virtual {p1}, @F->l()Z
    move-result v3
    :decide
    iget v4, p0, @H->retryAttempts:I
    invoke-static {v0, v1, v2, v3, v4}, @G->decision(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;ZI)I
    move-result v0
    if-eqz v0, :stock
    if-ltz v0, :excluded
    iget-object v0, p0, @H->reconnectRunnable:Ljava/lang/Runnable;
    if-nez v0, :excluded
    iget-object v0, p0, @H->graceRunnable:Ljava/lang/Runnable;
    if-nez v0, :excluded
    invoke-direct {p0}, @H->p134Allowed()Z
    move-result v0
    if-eqz v0, :excluded
    iget-object v5, p0, @H->p134Grant:@G
    if-eqz v5, :changed
    invoke-virtual {v5, p0}, @G->ready(Landroid/content/Context;)Z
    move-result v0
    if-eqz v0, :changed
    const-string v0, "usb retry134 transient retry=1 delay_ms=1500"
    invoke-direct {p0, v0}, @H->p134Log(Ljava/lang/String;)V
    invoke-direct {p0}, @H->closeSessionOnly()V
    const-string v0, "请解锁 iPhone，保持 USB 连接并点击重试。"
    const-wide/16 v1, 0x5dc
    const/4 v3, 0x0
    invoke-direct {p0, v0, v1, v2, v3}, @H->scheduleReconnect(Ljava/lang/String;JZ)V
    iget-object v0, p0, @H->reconnectRunnable:Ljava/lang/Runnable;
    if-eqz v0, :handled
    iput-object v5, p0, @H->p134Expected:@G
    :handled
    const/4 v0, 0x1
    return v0
    :stock
    const/4 v0, 0x0
    return v0
    :spent
    const-string v0, "usb retry134 skipped=budget"
    goto :log
    :excluded
    const-string v0, "usb retry134 skipped=policy"
    goto :log
    :changed
    const-string v0, "usb retry134 skipped=grant_or_device"
    :log
    invoke-direct {p0, v0}, @H->p134Log(Ljava/lang/String;)V
    const/4 v0, -0x1
    return v0
.end method

.method private final p134Stop()V
    .locals 2
    const-string v0, "USB 设备或授权已变化，请确认 iPhone 和连接授权后重试。"
    const-string v1, "usb_retry_recheck"
    invoke-direct {p0, v0, v1}, @H->fail(Ljava/lang/String;Ljava/lang/String;)V
    return-void
.end method

# Enter the existing attach-aware grace period on an ordinary link loss.
# A new retry after a first failure never starts a different transport.
.method private final p134Grace()V
    .locals 1
    invoke-direct {p0}, @H->closeSessionOnly()V
    sget-object v0, @S->LINK_LOST:@S
    iput-object v0, p0, @H->state:@S
    const-string v0, "usb retry134 absent grace_ms=3000"
    invoke-direct {p0, v0}, @H->p134Log(Ljava/lang/String;)V
    const-string v0, "usb settling"
    invoke-direct {p0, v0}, @H->startGraceTimer(Ljava/lang/String;)V
    return-void
.end method

.method private final p134Resume()V
    .locals 4
    iget-object v0, p0, @H->state:@S
    sget-object v1, @S->LINK_LOST:@S
    if-ne v0, v1, :end
    invoke-direct {p0}, @H->p134Allowed()Z
    move-result v0
    if-eqz v0, :stop
    iget-object v2, p0, @H->p134Expected:@G
    if-eqz v2, :ordinary
    invoke-virtual {v2, p0}, @G->ready(Landroid/content/Context;)Z
    move-result v0
    if-eqz v0, :changed
    const-string v0, "usb retry134 resume=granted"
    invoke-direct {p0, v0}, @H->p134Log(Ljava/lang/String;)V
    # The original session was retired before posting. Reuse the original
    # awaitClosed, settle and controller pipeline without reopening consent UI.
    sget-object v0, Lcom/carmore/app/WirelessCarPlaySettings;->Companion:Lcom/carmore/app/WirelessCarPlaySettings$Companion;
    invoke-virtual {v0, p0}, Lcom/carmore/app/WirelessCarPlaySettings$Companion;->read(Landroid/content/Context;)Lcom/carmore/app/WirelessCarPlaySettings;
    move-result-object v1
    sget-object v0, @T->H5:@T
    invoke-direct {p0, v0, v1}, @H->startSession(@TLcom/carmore/app/WirelessCarPlaySettings;)V
    iget-object v0, p0, @H->state:@S
    sget-object v1, @S->STARTING:@S
    if-ne v0, v1, :end
    iput-object v2, p0, @H->p134Expected:@G
    return-void
    :ordinary
    invoke-direct {p0}, @H->hasAppleUsbDevice()Z
    move-result v0
    if-eqz v0, :absent
    invoke-direct {p0}, @H->closeSessionOnly()V
    const/4 v0, 0x1
    invoke-direct {p0, v0}, @H->p134Continue(Z)V
    return-void
    :absent
    invoke-direct {p0}, @H->p134Grace()V
    return-void
    :changed
    invoke-direct {p0}, @H->p134Stop()V
    return-void
    :stop
    const-string v0, "usb retry134 cancelled=host"
    invoke-direct {p0, v0}, @H->p134Log(Ljava/lang/String;)V
    invoke-direct {p0}, @H->cancelTimers()V
    invoke-direct {p0}, @H->stopKeepAliveService()V
    :end
    return-void
.end method

# For the extra retry, check again after the old controller finished closing.
.method private final p134BeforeOpen()Z
    .locals 2
    iget-object v0, p0, @H->p134Expected:@G
    if-eqz v0, :normal
    invoke-direct {p0}, @H->p134Allowed()Z
    move-result v1
    if-eqz v1, :invalid
    invoke-virtual {v0, p0}, @G->ready(Landroid/content/Context;)Z
    move-result v1
    if-eqz v1, :invalid
    const-string v1, "usb retry134 recheck=ready"
    invoke-direct {p0, v1}, @H->p134Log(Ljava/lang/String;)V
    :normal
    const/4 v0, 0x1
    return v0
    :invalid
    invoke-direct {p0}, @H->p134Stop()V
    const/4 v0, 0x0
    return v0
.end method
