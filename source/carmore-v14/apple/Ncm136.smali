# Private methods on pp, used only in runStack and its existing Air135 events.
# No bridges, endpoints or callbacks are retained by the metrics instance.
.method private final ncm136Arm(Lcom/shilapi/xcertplay/transport/NcmUsbBridge;)V
    .locals 1
    :try_start
    iget-object v0, p0, Lcom/carmore/shaded/pp;->ncm136:Lcom/carmore/app/Ncm136;
    if-nez v0, :done
    new-instance v0, Lcom/carmore/app/Ncm136;
    invoke-direct {v0}, Lcom/carmore/app/Ncm136;-><init>()V
    invoke-virtual {p1, v0}, Lcom/shilapi/xcertplay/transport/NcmUsbBridge;->ncm136Arm(Lcom/carmore/app/Ncm136;)V
    iput-object v0, p0, Lcom/carmore/shaded/pp;->ncm136:Lcom/carmore/app/Ncm136;
    :try_end
    .catchall {:try_start .. :try_end} :drop
    :done
    return-void
    :drop
    move-exception v0
    return-void
.end method

.method private final ncm136Port(I)V
    .locals 1
    :try_start
    iget-object v0, p0, Lcom/carmore/shaded/pp;->ncm136:Lcom/carmore/app/Ncm136;
    if-eqz v0, :done
    invoke-virtual {v0, p1}, Lcom/carmore/app/Ncm136;->listen(I)V
    :try_end
    .catchall {:try_start .. :try_end} :drop
    :done
    return-void
    :drop
    move-exception v0
    return-void
.end method

.method private final ncm136Sample(I)V
    .locals 3
    :try_start
    # Ignore earlier phases, including the in-lock NCM bulk OUT callback.
    const/16 v0, 0x40
    if-lt p1, v0, :done
    iget-object v0, p0, Lcom/carmore/shaded/pp;->ncm136:Lcom/carmore/app/Ncm136;
    if-eqz v0, :done
    iget-object v1, p0, Lcom/carmore/shaded/pp;->a7:Ljava/lang/Long;
    invoke-virtual {v0, p1, v1}, Lcom/carmore/app/Ncm136;->sample(ILjava/lang/Long;)Ljava/lang/String;
    move-result-object v0
    if-eqz v0, :done
    iget-object v1, p0, Lcom/carmore/shaded/pp;->S5:Landroid/content/Context;
    sget-object v2, Lcom/carmore/app/CarPlayDiagnostics;->INSTANCE:Lcom/carmore/app/CarPlayDiagnostics;
    invoke-virtual {v2, v1, v0}, Lcom/carmore/app/CarPlayDiagnostics;->event(Landroid/content/Context;Ljava/lang/String;)V
    :try_end
    .catchall {:try_start .. :try_end} :drop
    :done
    return-void
    :drop
    move-exception v0
    return-void
.end method
