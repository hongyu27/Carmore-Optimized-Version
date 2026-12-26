# No static connection state. The host and its listener already serialize these calls on main.
.method private final p135Policy()@R
    .locals 1
    iget-object v0, p0, @H->p135Usb:@R
    if-nez v0, :done
    new-instance v0, @R
    invoke-direct {v0}, @R-><init>()V
    iput-object v0, p0, @H->p135Usb:@R
    :done
    return-object v0
.end method

.method private final p135Node()@N
    .locals 1
    :try_start
    const-string v0, "usb"
    invoke-virtual {p0, v0}, Landroid/content/Context;->getSystemService(Ljava/lang/String;)Ljava/lang/Object;
    move-result-object v0
    check-cast v0, Landroid/hardware/usb/UsbManager;
    invoke-static {v0}, Lcom/carmore/app/UsbReopenKt;->currentAppleNode(Landroid/hardware/usb/UsbManager;)@N
    move-result-object v0
    :try_end
    .catch Ljava/lang/RuntimeException; {:try_start .. :try_end} :no_node
    return-object v0
    :no_node
    move-exception v0
    const/4 v0, 0x0
    return-object v0
.end method

.method private final p135Bind()V
    .locals 2
    invoke-direct {p0}, @H->p135Policy()@R
    move-result-object v0
    invoke-direct {p0}, @H->p135Node()@N
    move-result-object v1
    invoke-virtual {v0, v1}, @R->bind(Ljava/lang/Object;)V
    return-void
.end method

# Invoked after the current-generation check, at wired ordinal 1 only.
.method static final p135Frame(@H)V
    .locals 2
    iget-object v0, p0, @H->activeTransport:@T
    sget-object v1, @T->H5:@T
    if-ne v0, v1, :done
    iget-object v0, p0, @H->state:@S
    sget-object v1, @S->CONNECTED:@S
    if-ne v0, v1, :done
    invoke-direct {p0}, @H->p135Policy()@R
    move-result-object v0
    invoke-virtual {v0}, @R->displayed()Z
    move-result v1
    if-nez v1, :done
    invoke-virtual {v0}, @R->frame()I
    move-result v0
    iput v0, p0, @H->retryAttempts:I
    const-string v0, "usb retry135 reset=first_frame"
    invoke-direct {p0, v0}, @H->p134Log(Ljava/lang/String;)V
    :done
    return-void
.end method

.method private final p135Stable()V
    .locals 1
    const/4 v0, 0x0
    iput-boolean v0, p0, @H->p135Limited:Z
    iget-object v0, p0, @H->p135Usb:@R
    if-eqz v0, :done
    invoke-virtual {v0}, @R->stable()V
    :done
    return-void
.end method

# Never turn an ordinary re-enumeration callback into a physical detach.
.method private final p135Missing()V
    .locals 2
    iget-object v0, p0, @H->p135Usb:@R
    if-eqz v0, :done
    iget-object v0, p0, @H->state:@S
    sget-object v1, @S->LINK_LOST:@S
    if-eq v0, v1, :waiting
    iget-boolean v0, p0, @H->p135Limited:Z
    if-eqz v0, :done
    :waiting
    iget-boolean v0, p0, @H->wirelessRetry:Z
    if-nez v0, :done
    iget-object v0, p0, @H->p134Expected:@G
    if-nez v0, :done
    invoke-static {p0}, @R->confirmedEmpty(Landroid/content/Context;)Z
    move-result v0
    if-eqz v0, :done
    iget-object v0, p0, @H->p135Usb:@R
    invoke-virtual {v0}, @R->absent()V
    :done
    return-void
.end method

# Only re-arm if the *single* Apple node changed or came back after observed absence.
.method private final p135Rescan()Z
    .locals 2
    iget-object v0, p0, @H->p135Usb:@R
    if-eqz v0, :no
    iget-object v1, p0, @H->p134Expected:@G
    if-nez v1, :no
    iget-boolean v1, p0, @H->wirelessRetry:Z
    if-nez v1, :no
    invoke-direct {p0}, @H->p135Node()@N
    move-result-object v1
    invoke-virtual {v0, v1}, @R->arrival(Ljava/lang/Object;)Z
    move-result v0
    if-eqz v0, :no
    const/4 v0, 0x0
    iput v0, p0, @H->retryAttempts:I
    iput-boolean v0, p0, @H->p135Limited:Z
    const-string v0, "usb retry135 reset=returned_node"
    invoke-direct {p0, v0}, @H->p134Log(Ljava/lang/String;)V
    const/4 v0, 0x1
    return v0
    :no
    const/4 v0, 0x0
    return v0
.end method

# A true return may preempt an ordinary timer. A duplicate intent leaves it armed.
.method private final p135Wake()V
    .locals 2
    iget-object v0, p0, @H->state:@S
    sget-object v1, @S->LINK_LOST:@S
    if-ne v0, v1, :done
    invoke-direct {p0}, @H->p134Allowed()Z
    move-result v0
    if-eqz v0, :done
    invoke-direct {p0}, @H->p135Rescan()Z
    move-result v0
    if-eqz v0, :done
    invoke-direct {p0}, @H->cancelTimers()V
    invoke-direct {p0}, @H->p134Resume()V
    :done
    return-void
.end method

# An explicit user action gets one fixed settle interval, with neither an
# increment nor a reset of the automatic budget. The original timer callback
# handles host cancellation, permission checks and wired-only resumption.
.method private final p135Manual()V
    .locals 5
    invoke-direct {p0}, @H->p134Allowed()Z
    move-result v0
    if-eqz v0, :done
    invoke-direct {p0}, @H->closeSessionOnly()V
    sget-object v0, @S->LINK_LOST:@S
    iput-object v0, p0, @H->state:@S
    const/4 v0, 0x0
    iput-boolean v0, p0, @H->wirelessRetry:Z
    const/4 v1, 0x2
    new-instance v2, Lcom/carmore/shaded/rp;
    invoke-direct {v2, p0, v0, v1}, Lcom/carmore/shaded/rp;-><init>(Ljava/lang/Object;ZI)V
    iput-object v2, p0, @H->reconnectRunnable:Ljava/lang/Runnable;
    iget-object v0, p0, @H->mainHandler:Landroid/os/Handler;
    const-wide/16 v3, 0x5dc
    invoke-virtual {v0, v2, v3, v4}, Landroid/os/Handler;->postDelayed(Ljava/lang/Runnable;J)Z
    move-result v0
    if-nez v0, :queued
    invoke-direct {p0}, @H->cancelTimers()V
    return-void
    :queued
    const-string v0, "usb retry135 manual delay_ms=1500 auto_unchanged=true"
    invoke-direct {p0, v0}, @H->p134Log(Ljava/lang/String;)V
    const-string v0, "正在重新连接 iPhone，请保持 USB 连接…"
    invoke-direct {p0, v0}, @H->setStatus(Ljava/lang/String;)V
    :done
    return-void
.end method

.method private final p135Dispatch(Ljava/lang/String;)Z
    .locals 2
    invoke-direct {p0}, @H->p135Policy()@R
    move-result-object v0
    iget v1, p0, @H->retryAttempts:I
    invoke-virtual {v0, p1, v1}, @R->action(Ljava/lang/String;I)I
    move-result v0
    if-eqz v0, :normal
    const/4 v1, 0x1
    if-ne v0, v1, :exhausted
    invoke-direct {p0}, @H->p135Manual()V
    goto :handled
    :exhausted
    const/4 v1, 0x2
    if-ne v0, v1, :unstable
    const-string v0, "有线自动重连次数已用完，请检查连接后重试。"
    const-string v1, "usb_retry_limit"
    goto :fail
    :unstable
    const-string v0, "有线连接连续中断，请检查数据线后重试。"
    const-string v1, "usb_unstable_limit"
    :fail
    const/4 p1, 0x1
    iput-boolean p1, p0, @H->p135Limited:Z
    invoke-direct {p0, v0, v1}, @H->fail(Ljava/lang/String;Ljava/lang/String;)V
    :handled
    const/4 v0, 0x1
    return v0
    :normal
    const/4 v0, 0x0
    return v0
.end method

# The outstanding grace timer handles a late device list, while a failed host
# must not be woken by a second copy of the original connection broadcast.
.method private final p135PermitAttach()Z
    .locals 1
    iget-boolean v0, p0, @H->p135Limited:Z
    if-nez v0, :guard
    iget-object v0, p0, @H->graceRunnable:Ljava/lang/Runnable;
    if-eqz v0, :allow
    iget-object v0, p0, @H->p135Usb:@R
    if-eqz v0, :allow
    :guard
    invoke-direct {p0}, @H->p134Allowed()Z
    move-result v0
    if-eqz v0, :done
    invoke-direct {p0}, @H->p135Rescan()Z
    move-result v0
    :done
    return v0
    :allow
    const/4 v0, 0x1
    return v0
.end method

.method private final p135Starting(@T)V
    .locals 1
    iget-object v0, p0, @H->p135Usb:@R
    if-eqz v0, :done
    sget-object v0, @T->H5:@T
    if-ne p1, v0, :forget
    iget-object v0, p0, @H->p135Usb:@R
    invoke-virtual {v0}, @R->starting()V
    return-void
    :forget
    const/4 v0, 0x0
    iput-object v0, p0, @H->p135Usb:@R
    iput-boolean v0, p0, @H->p135Limited:Z
    :done
    return-void
.end method
