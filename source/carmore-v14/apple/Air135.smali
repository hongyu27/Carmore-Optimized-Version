# All methods belong to pp. The log receives only fixed stage names.
.method private final air135Open()V
    .locals 1
    :try_start
    iget-object v0, p0, Lcom/carmore/shaded/pp;->air135Seen:Ljava/util/concurrent/atomic/AtomicInteger;
    if-nez v0, :done
    new-instance v0, Ljava/util/concurrent/atomic/AtomicInteger;
    invoke-direct {v0}, Ljava/util/concurrent/atomic/AtomicInteger;-><init>()V
    iput-object v0, p0, Lcom/carmore/shaded/pp;->air135Seen:Ljava/util/concurrent/atomic/AtomicInteger;
    :try_end
    .catchall {:try_start .. :try_end} :drop
    :done
    return-void
    :drop
    move-exception v0
    return-void
.end method

.method private final air135Progress(Ljava/lang/String;)V
    .locals 1
    :try_start
    const-string v0, "iap2 identification accepted"
    invoke-virtual {v0, p1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
    move-result v0
    if-eqz v0, :auth
    const/4 v0, 0x1
    goto :emit
    :auth
    const-string v0, "iap2 authentication accepted"
    invoke-virtual {v0, p1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
    move-result v0
    if-eqz v0, :start
    const/4 v0, 0x2
    goto :emit
    :start
    const-string v0, "iap2 tx=0x4301 carplay-start-session"
    invoke-virtual {v0, p1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
    move-result v0
    if-eqz v0, :again
    const/4 v0, 0x4
    goto :emit
    :again
    const-string v0, "iap2 tx=0x4301 carplay-start-session again: no AirPlay connection since the USB network opened"
    invoke-virtual {v0, p1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
    move-result v0
    if-eqz v0, :done
    const/16 v0, 0x10
    :emit
    invoke-direct {p0, v0}, Lcom/carmore/shaded/pp;->air135Mark(I)V
    :try_end
    .catchall {:try_start .. :try_end} :drop
    :done
    return-void
    :drop
    move-exception v0
    return-void
.end method

.method private final air135Ncm(Ljava/lang/String;)V
    .locals 1
    :try_start
    iget-object v0, p0, Lcom/carmore/shaded/pp;->air135Seen:Ljava/util/concurrent/atomic/AtomicInteger;
    if-eqz v0, :done
    const-string v0, "NCM bulk-out ready after "
    invoke-virtual {p1, v0}, Ljava/lang/String;->startsWith(Ljava/lang/String;)Z
    move-result v0
    if-eqz v0, :done
    const/16 v0, 0x20
    invoke-direct {p0, v0}, Lcom/carmore/shaded/pp;->air135Mark(I)V
    :try_end
    .catchall {:try_start .. :try_end} :drop
    :done
    return-void
    :drop
    move-exception v0
    return-void
.end method

.method private final air135Tcp(Ljava/lang/String;)V
    .locals 1
    :try_start
    iget-object v0, p0, Lcom/carmore/shaded/pp;->air135Seen:Ljava/util/concurrent/atomic/AtomicInteger;
    if-eqz v0, :done
    const-string v0, "airplay TCP accepted family=IPv6"
    invoke-virtual {v0, p1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
    move-result v0
    if-nez v0, :accepted
    const-string v0, "airplay TCP accepted family=IPv4"
    invoke-virtual {v0, p1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
    move-result v0
    if-eqz v0, :done
    :accepted
    const/16 v0, 0x40
    invoke-direct {p0, v0}, Lcom/carmore/shaded/pp;->air135Mark(I)V
    :try_end
    .catchall {:try_start .. :try_end} :drop
    :done
    return-void
    :drop
    move-exception v0
    return-void
.end method

# The mask only grows, so an unsuccessful CAS means another stage was claimed.
# Never acquire a transport lock or influence the existing retry decision.
.method private final air135Mark(I)V
    .locals 4
    :try_start
    iget-object v0, p0, Lcom/carmore/shaded/pp;->air135Seen:Ljava/util/concurrent/atomic/AtomicInteger;
    if-eqz v0, :done
    :claim
    iget-boolean v1, p0, Lcom/carmore/shaded/pp;->q6:Z
    if-nez v1, :done
    invoke-virtual {v0}, Ljava/util/concurrent/atomic/AtomicInteger;->get()I
    move-result v1
    and-int v2, v1, p1
    if-eqz v2, :new_stage
    # Distinguish a new availability request from the timed StartAgain branch.
    const/4 v2, 0x4
    if-ne p1, v2, :done
    const/16 p1, 0x8
    goto :claim
    :new_stage
    or-int v2, v1, p1
    invoke-virtual {v0, v1, v2}, Ljava/util/concurrent/atomic/AtomicInteger;->compareAndSet(II)Z
    move-result v2
    if-eqz v2, :claim
    sparse-switch p1, :stages
    goto :done
    :ident
    const-string v3, "wired135 stage=identification_ok"
    goto :emit
    :auth
    const-string v3, "wired135 stage=authentication_ok"
    goto :emit
    :sent
    const-string v3, "wired135 stage=start_sent"
    goto :emit
    :repeated
    const-string v3, "wired135 stage=start_repeated"
    goto :emit
    :again
    const-string v3, "wired135 stage=start_again"
    goto :emit
    :ncm
    const-string v3, "wired135 stage=ncm_out_ready"
    goto :emit
    :tcp
    const-string v3, "wired135 stage=tcp_accepted"
    goto :emit
    :hold
    const-string v3, "wired135 stage=watchdog_hold"
    goto :emit
    :timeout
    const-string v3, "wired135 stage=watchdog_timeout"
    :emit
    iget-object v1, p0, Lcom/carmore/shaded/pp;->S5:Landroid/content/Context;
    sget-object v2, Lcom/carmore/app/CarPlayDiagnostics;->INSTANCE:Lcom/carmore/app/CarPlayDiagnostics;
    invoke-virtual {v2, v1, v3}, Lcom/carmore/app/CarPlayDiagnostics;->event(Landroid/content/Context;Ljava/lang/String;)V
    :try_end
    .catchall {:try_start .. :try_end} :drop
    :done
    return-void
    :drop
    move-exception v0
    return-void

    :stages
    .sparse-switch
        0x1 -> :ident
        0x2 -> :auth
        0x4 -> :sent
        0x8 -> :repeated
        0x10 -> :again
        0x20 -> :ncm
        0x40 -> :tcp
        0x80 -> :hold
        0x100 -> :timeout
    .end sparse-switch
.end method
