"""T2 only. Keep music writes and track retirement bound to the active CarLife flow."""
from phone119 import once

REC = 'LCarMoreProjectionRecovery;'
CLEANUP = 'LCarMoreProjectionRecovery$Cleanup;'
AUDIO = 'Lcom/carmore/carlife/AudioRetirement;'
MUSIC = 'Lcom/carmore/carlife/MusicWrite;'
REPORT = 'Lcom/carmore/carlife/AudioRetirement$Reporter;'
EXEC = 'Ljava/util/concurrent/Executor;'
TRACK = 'Landroid/media/AudioTrack;'
OBJ = 'Ljava/lang/Object;'


def player(src):
    # c() replaces the flow, f() starts three readers and three playback
    # threads on the main handler. Snapshot only after all have started.
    anchor = '    invoke-interface {v0}, Le;->d()V'
    src = once(src, anchor, anchor + """
    invoke-direct {p0}, Lgn1;->cmWatchAudio()V""")
    watch = """
.method private cmWatchAudio()V
    .locals 7
    iget-object v0, p0, Lgn1;->d:Ljava/lang/Object;
    iget-object v1, p0, Lgn1;->c:Ljava/lang/Object;
    check-cast v1, Ltf1;
    iget-object v1, v1, Ltf1;->c:Lx00;
    iget-object v2, p0, Lgn1;->a:Ljava/lang/Object;
    check-cast v2, Lxj1;
    iget-object v2, v2, Lxj1;->d:Lx00;
    iget-object v3, p0, Lgn1;->b:Ljava/lang/Object;
    check-cast v3, Lwf2;
    iget-object v3, v3, Lwf2;->d:Lx00;
"""
    for flow, thread in (('d', 'c'), ('g', 'f')):
        watch += f"""    instance-of v4, v0, L{flow};
    if-eqz v4, :skip_{flow}
    check-cast v0, L{flow};
"""
        for reg, slot in enumerate('efg', 4):
            watch += f'    iget-object v{reg}, v0, L{flow};->{slot}:L{thread};\n'
        watch += f"""    goto :watch
    :skip_{flow}
"""
    return src + watch + f"""    return-void
    :watch
    invoke-static/range {{v0 .. v6}}, {AUDIO}->watch({OBJ}{'Ljava/lang/Thread;' * 6})V
    return-void
.end method
"""


def cleanup(src):
    src = once(src, '.implements Ljava/lang/Runnable;',
               '.implements Ljava/lang/Runnable;\n.implements ' + REPORT)
    src = once(src, '# instance fields', '# instance fields\n.field private cmFlow:' + OBJ)
    anchor = f'    iput-wide p4, p0, {CLEANUP}->retry:J'
    # p1 (main) is already stored. Do not create a player for failed attempts.
    src = once(src, anchor, anchor + f"""
    sget-object p1, Lgn1;->i:Lgn1;
    if-eqz p1, :no_player
    iget-object p1, p1, Lgn1;->d:{OBJ}
    iput-object p1, p0, {CLEANUP}->cmFlow:{OBJ}
    :no_player""")
    # A socket reader or player may still be finishing when transport cleanup
    # returns. Schedule the SAME callback once while admission remains closed.
    # Failed cleanup and missing/finished workers keep the original fast path.
    src = once(src, '    goto :goto_7e', f"""    iget-object v2, p0, {CLEANUP}->cmFlow:{OBJ}
    invoke-static {{v2}}, {AUDIO}->needsGrace({OBJ})Z
    move-result v2
    if-eqz v2, :goto_7e
    const-wide/16 v2, 0x3c
    invoke-virtual {{v0, v1, v2, v3}}, Landroid/os/Handler;->postDelayed(Ljava/lang/Runnable;J)Z
    move-result v2
    if-eqz v2, :goto_7e
    return-void""")
    anchor = '.method private complete()V\n    .registers 7'
    # This is the main handler callback. No connection may be admitted until
    # the original code below clears cleaning. Never touch the pause path.
    src = once(src, anchor, anchor + f"""
    iget-object v0, p0, {CLEANUP}->cmFlow:{OBJ}
    const/4 v1, 0x0
    iput-object v1, p0, {CLEANUP}->cmFlow:{OBJ}
    if-eqz v0, :no_audio
    invoke-static {{v0, p0}}, {REC}->cmRetireAudio({OBJ}{REPORT})V
    :no_audio""")
    return src + """
.method public final audioResult(Ljava/lang/String;)V
    .locals 0
    invoke-static {p1}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    return-void
.end method
"""


def recovery(src):
    # cd, ed and fd are reused. Follow the captured flow to its own holder
    # instead of releasing every static track in the process.
    return src + f"""
.method public static cmMusicActive(Lyc;)Z
    .locals 3
    sget-boolean v0, {REC}->cleaning:Z
    if-nez v0, :no
    sget-boolean v0, {REC}->pendingLoss:Z
    if-nez v0, :no
    sget-boolean v0, {REC}->stopped:Z
    if-nez v0, :no
    sget-object v0, Lr00;->k:Lr00;
    if-eqz v0, :no
    iget-boolean v0, v0, Lr00;->i:Z
    if-eqz v0, :no
    sget-object v0, Lgn1;->i:Lgn1;
    if-eqz v0, :no
    iget-object v0, v0, Lgn1;->d:{OBJ}
    instance-of v1, v0, Ld;
    if-eqz v1, :no
    check-cast v0, Ld;
    iget-object v1, v0, Ld;->e:Lc;
    invoke-static {{}}, Ljava/lang/Thread;->currentThread()Ljava/lang/Thread;
    move-result-object v2
    if-ne v1, v2, :no
    iget-object v0, v0, Ld;->d:Lp8;
    instance-of v1, v0, Lo8;
    if-eqz v1, :no
    check-cast v0, Lo8;
    iget-boolean v1, v0, Lo8;->f:Z
    if-nez v1, :no
    # l(false) marks pause before the underlying pause can take the writer
    # lock. A stream transition also marks g until one old packet is discarded.
    iget-boolean v1, v0, Lo8;->e:Z
    if-eqz v1, :no
    iget-boolean v1, v0, Lo8;->g:Z
    if-nez v1, :no
    iget-object v0, v0, Lo8;->a:Lyc;
    if-ne v0, p0, :no
    const/4 v0, 0x1
    return v0
    :no
    const/4 v0, 0x0
    return v0
.end method

.method public static cmRetireAudio({OBJ}{REPORT})V
    .locals 4
    :start
    invoke-static {{}}, Landroid/os/Looper;->myLooper()Landroid/os/Looper;
    move-result-object v0
    invoke-static {{}}, Landroid/os/Looper;->getMainLooper()Landroid/os/Looper;
    move-result-object v1
    if-ne v0, v1, :skip
    sget-boolean v0, {REC}->cleaning:Z
    if-eqz v0, :skip
    sget-object v0, Lr00;->k:Lr00;
    if-eqz v0, :skip
    iget-boolean v1, v0, Lr00;->h:Z
    if-nez v1, :skip
    iget-boolean v1, v0, Lr00;->i:Z
    if-nez v1, :skip
    sget-object v0, Lv00;->o:Lv00;
    if-eqz v0, :skip
    iget-object v1, v0, Lv00;->activeSocketAttempt:Ljava/util/concurrent/CountDownLatch;
    if-nez v1, :skip
    sget-object v0, Lgn1;->i:Lgn1;
    if-eqz v0, :skip
    iget-object v1, v0, Lgn1;->d:{OBJ}
    if-ne v1, p0, :skip
    invoke-static {{p0}}, {AUDIO}->blocked({OBJ})Ljava/lang/String;
    move-result-object v2
    if-nez v2, :reason
    sget-object v3, {REC}->recovery:Ljava/util/concurrent/ScheduledExecutorService;
    iget-object v0, v0, Lgn1;->e:{OBJ}
    instance-of v2, v1, Ld;
    if-eqz v2, :single
    check-cast v1, Ld;
    iget-object v1, v1, Ld;->d:Lp8;
    if-ne v1, v0, :skip
    check-cast v0, Lo8;
    iget-object v0, v0, Lo8;->a:Lyc;
    instance-of v2, v0, Lcd;
    if-eqz v2, :second
    check-cast v0, Lcd;
    invoke-virtual {{v0, p0, v3, p1}}, Lcd;->cmRetire({OBJ}{EXEC}{REPORT})V
    goto :done
    :second
    instance-of v2, v0, Led;
    if-eqz v2, :skip
    check-cast v0, Led;
    invoke-virtual {{v0, p0, v3, p1}}, Led;->cmRetire({OBJ}{EXEC}{REPORT})V
    goto :done
    :single
    instance-of v2, v1, Lg;
    if-eqz v2, :skip
    check-cast v1, Lg;
    iget-object v1, v1, Lg;->d:Lp8;
    if-ne v1, v0, :skip
    check-cast v0, Lq8;
    iget-object v0, v0, Lq8;->i:Lfd;
    invoke-virtual {{v0, p0, v3, p1}}, Lfd;->cmRetire({OBJ}{EXEC}{REPORT})V
    goto :done
    :skip
    const-string v2, "audio cleanup skipped ownership"
    :reason
    invoke-interface {{p1, v2}}, {REPORT}->audioResult(Ljava/lang/String;)V
    :end
    .catch Ljava/lang/RuntimeException; {{:start .. :end}} :unavailable
    :done
    return-void
    :unavailable
    move-exception v0
    return-void
.end method
"""


def music(src, name):
    own = 'L' + name + ';->'
    lock, focused = ('p', 'o') if name == 'cd' else ('x', 'w')
    # Only the dual music call site, never d(I[B) (navigation / speech).
    header = '.method public final b(I[B)V\n'
    head, method = src.split(header)
    body, rest = method.split('.end method', 1)
    call = f'    invoke-direct {{p0, v0, p2, p1}}, {own}cmMusicBytes({TRACK}[BI)I'
    if name == 'ed':
        # Existing two-second audit must use accepted bytes for both the volume
        # sample and count. Charge a missed suffix to dropped bytes only once.
        call += """
    move-result v0
    if-ge v0, p1, :measured
    sub-int p1, p1, v0
    iget-wide v5, p0, Led;->i:J
    int-to-long v7, p1
    add-long/2addr v5, v7
    iput-wide v5, p0, Led;->i:J
    const/4 v5, 0x4
    iput v5, p0, Led;->j:I
    :measured
    move p1, v0"""
        label = r'    const-string v2, "\u65e0"'
        body = once(body, label, """    const/4 v2, 0x4
    if-ne v7, v2, :ordinary
    const-string v2, "AudioTrack incomplete"
    goto :goto_c5
    :ordinary
""" + label)
    body = once(body, f'    invoke-virtual {{v0, p2, v1, p1}}, {TRACK}->write([BII)I', call)
    return head + header + body + '.end method' + rest + f"""
.method private cmMusicBytes({TRACK}[BI)I
    .locals 3
    invoke-static {{p0}}, {REC}->cmMusicActive(Lyc;)Z
    move-result v0
    if-eqz v0, :done
    invoke-static {{p1, p2, p3}}, {MUSIC}->first({TRACK}[BI)I
    move-result v0
    if-lez v0, :done
    if-ge v0, p3, :done
    iget-object v1, p0, {own}{lock}:{OBJ}
    monitor-enter v1
    :check
    iget-boolean v2, p0, {own}{focused}:Z
    monitor-exit v1
    :checked
    .catchall {{:check .. :checked}} :unlock
    if-eqz v2, :done
    iget-object v1, p0, {own}a:{TRACK}
    if-ne v1, p1, :done
    invoke-static {{p0}}, {REC}->cmMusicActive(Lyc;)Z
    move-result v1
    if-eqz v1, :done
    sget v1, Landroid/os/Build$VERSION;->SDK_INT:I
    invoke-static {{p1, p2, p3, v0, v1}}, {MUSIC}->tail({TRACK}[BIII)I
    move-result v0
    :done
    return v0
    :unlock
    move-exception v0
    monitor-exit v1
    throw v0
.end method
"""


def holder(src, name):
    dual = name != 'fd'
    if dual:
        src = music(src, name)
    own = 'L' + name + ';->'
    detach = f"""
.method public final cmRetire({OBJ}{EXEC}{REPORT})V
    .locals 4
    const/4 v2, 0x0
    iget-object v0, p0, {own}a:{TRACK}
    iput-object v2, p0, {own}a:{TRACK}
"""
    if dual:
        detach += f"""    iget-object v1, p0, {own}b:{TRACK}
    iput-object v2, p0, {own}b:{TRACK}
"""
    else:
        detach += '    const/4 v1, 0x0\n'
    detach += f"""    invoke-static {{p1, p2, p3, v0, v1}}, {AUDIO}->submit({OBJ}{EXEC}{REPORT}{TRACK}{TRACK})Z
    move-result v3
    if-nez v3, :accepted
    iput-object v0, p0, {own}a:{TRACK}
"""
    if dual:
        detach += f'    iput-object v1, p0, {own}b:{TRACK}\n'
    detach += f"""    const-string v0, "audio cleanup skipped submission"
    invoke-interface {{p3, v0}}, {REPORT}->audioResult(Ljava/lang/String;)V
    return-void
    :accepted
"""
    if dual:
        detach += f"""    iput-object v2, p0, {own}cmPrompt:Lcom/carmore/carlife/PromptAudio;
    invoke-static {{p0}}, Lcom/carmore/carlife/Ducking;->release({OBJ})V
"""
    return src + detach + """    return-void
.end method
"""


def patch(root):
    patches = {'gn1': player, 'CarMoreProjectionRecovery': recovery,
               'CarMoreProjectionRecovery$Cleanup': cleanup}
    for name in ('cd', 'ed', 'fd'):
        patches[name] = lambda s, name=name: holder(s, name)
    for name, rewrite in patches.items():
        path = root / (name + '.smali')
        path.write_text(rewrite(path.read_text()))
    return {name + '.smali' for name in patches}
