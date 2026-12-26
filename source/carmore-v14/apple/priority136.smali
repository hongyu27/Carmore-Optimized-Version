.method public final p136Log(Ljava/lang/String;)V
    .locals 0
    invoke-direct {p0, p1}, @H->p134Log(Ljava/lang/String;)V
    return-void
.end method

.method private final p136Stop()V
    .locals 2
    iget-object v0, p0, @H->p136Usb:@P
    if-eqz v0, :done
    const/4 v1, 0x0
    iput-object v1, p0, @H->p136Usb:@P
    invoke-virtual {v0}, @P->stop()V
    :done
    return-void
.end method

.method private final p136Arm()V
    .locals 2
    iget-object v0, p0, @H->activeTransport:@T
    sget-object v1, @T->I5:@T
    if-ne v0, v1, :done
    iget-boolean v0, p0, @H->backgroundHold:Z
    if-nez v0, :done
    iget-boolean v0, p0, @H->manualDisconnect:Z
    if-nez v0, :done
    iget-boolean v0, p0, @H->destroyRequested:Z
    if-nez v0, :done
    iget-object v0, p0, @H->p136Usb:@P
    if-nez v0, :hint
    new-instance v0, @P
    iget-object v1, p0, @H->mainHandler:Landroid/os/Handler;
    invoke-direct {v0, p0, v1}, @P-><init>(Landroid/app/Activity;Landroid/os/Handler;)V
    iput-object v0, p0, @H->p136Usb:@P
    :hint
    invoke-virtual {v0}, @P->hint()V
    :done
    return-void
.end method

.method public final p136Tick(@P)V
    .locals 2
    if-eqz p1, :done
    iget-object v0, p0, @H->p136Usb:@P
    if-ne p1, v0, :done
    iget-object v0, p0, @H->activeTransport:@T
    sget-object v1, @T->I5:@T
    if-ne v0, v1, :stop
    iget-object v0, p0, @H->state:@S
    sget-object v1, @S->CONNECTED:@S
    if-eq v0, v1, :foreground
    sget-object v1, @S->STARTING:@S
    if-ne v0, v1, :stop
    :foreground
    iget-boolean v0, p0, @H->resumedForMusic:Z
    if-eqz v0, :done
    iget-boolean v0, p0, @H->staleReturn:Z
    if-nez v0, :done
    invoke-virtual {p1}, @P->sample()Z
    move-result v0
    if-eqz v0, :done
    invoke-direct {p0}, @H->p134Allowed()Z
    move-result v0
    if-eqz v0, :stop
    invoke-virtual {p1}, @P->ready()Z
    move-result v0
    if-eqz v0, :done
    invoke-direct {p0}, @H->p134Allowed()Z
    move-result v0
    if-eqz v0, :stop
    const-string v0, "usb priority136 takeover"
    invoke-direct {p0, v0}, @H->p134Log(Ljava/lang/String;)V
    invoke-direct {p0}, @H->closeSessionOnly()V
    const/4 v0, 0x0
    iput v0, p0, @H->retryAttempts:I
    invoke-direct {p0}, @H->beginConnection()V
    return-void
    :stop
    invoke-direct {p0}, @H->p136Stop()V
    :done
    return-void
.end method
