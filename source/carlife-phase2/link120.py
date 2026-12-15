"""CarLife USB sessions. Apply to the checked 116 classes after the 118/119 hooks."""
from pathlib import Path
from usb118 import ACT, GATE, REC, USB, once
from pipe119 import PIPE
from usb_io import USB as CONNECTION


def validator(s):
    # Ask the very same protobuf parser that mv uses. The USB body buffer
    # can be much larger than this command. Never pass bytes from the old tail.
    status = ('Lcom/baidu/carlife/protobuf/CarlifeProtocolVersionMatchStatusProto'
              '$CarlifeProtocolVersionMatchStatus;')
    return s + """
.method public final rememberExit(J)V
    .locals 1
    sget-object v0, @act->P1:@act
    invoke-static {v0, p1, p2}, Lcom/carmore/carlife/UsbExit;->remember(Landroid/content/Context;J)V
    return-void
.end method

.method public final validReply([BI)Z
    .locals 1
    :try_reply
    const/16 v0, 0x8
    invoke-static {p1, v0, p2}, Ljava/util/Arrays;->copyOfRange([BII)[B
    move-result-object v0
    invoke-static {v0}, @status->parseFrom([B)@status
    move-result-object v0
    invoke-virtual {v0}, @status->hasMatchStatus()Z
    move-result v0
    :end_reply
    .catch Ljava/lang/Exception; {:try_reply .. :end_reply} :invalid
    return v0
    :invalid
    move-exception v0
    const/4 v0, 0x0
    return v0
.end method
""".replace('@status',status)


def reader(s):
    # cmRead returned a complete body and verified the reader + handle identity.
    # Jump to the original next-frame path before a synchronous socket write.
    return once(s, """    :cond_109
    iget v4, p0, Ll;->Y:I""", """    :cond_109
    iget-object v4, p0, Ll;->cmUsb:@connection
    invoke-static {v4}, @pipe->forward(@connection)Z
    move-result v4
    if-eqz v4, :cond_131
    iget v4, p0, Ll;->Y:I""")


def scanner(s):
    # Both the socket startup loop and the local "connected" loop run on k.
    # cmLost rechecks k and the mode under the original r00 monitor.
    for reg, target in [('v11','cond_217'), ('v2','cond_1c2')]:
        old = f"""    invoke-static {{}}, LCarMoreAoaStartup;->transportPresent()Z

    move-result {reg}

    if-eqz {reg}, :{target}"""
        s = once(s, old, old + f"""
    invoke-virtual {{v1}}, Lk;->cmExpired()Z
    move-result {reg}
    if-nez {reg}, :{target}""")
    return s + """
.method public final cmExpired()Z
    .locals 2
    invoke-static {}, Lo;->j()Lo;
    move-result-object v0
    iget-object v0, v0, Lo;->f:@connection
    if-eqz v0, :no
    invoke-static {}, Ln;->a()Ln;
    move-result-object v1
    iget-object v1, v1, Ln;->b:Lk;
    if-ne v1, p0, :no
    invoke-static {v0}, @pipe->expired(@connection)Z
    move-result v0
    return v0
    :no
    const/4 v0, 0x0
    return v0
.end method
"""


def attach(s):
    anchor = '    :cm_allow_attach\n\n\n    .line 90\n    invoke-static {}, Lo;->j()Lo;'
    s = once(s, anchor, """    :cm_allow_attach
    if-eqz p2, :cm_normal
    sget-object v2, @act->P1:@act
    if-nez v2, :cm_normal
    invoke-static {p0}, Lcom/carmore/carlife/UsbExit;->blockReceiver(Landroid/content/Context;)Z
    move-result v2
    if-eqz v2, :cm_normal
    const-string v2, "USB auto-launch ignored after exit"
    invoke-static {v2}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    return-void
    :cm_normal
    invoke-static {}, Lo;->j()Lo;""")
    anchor = '    invoke-static {v1, v4}, '+GATE+'->attach(Ljava/lang/String;Ljava/util/Map;)Z'
    return once(s, anchor, """    invoke-static {}, Landroid/os/SystemClock;->elapsedRealtime()J
    move-result-wide v2
    invoke-static {v1, v4, v2, v3}, @gate->attach(Ljava/lang/String;Ljava/util/Map;J)Z""")


def cleanup(s):
    anchor = '    invoke-virtual {v0}, Ln;->h()V'
    s = once(s, anchor, """    iget-object v5, v2, Lo;->f:@connection
    invoke-static {v5}, @pipe->plan(@connection)@pipe
    move-result-object v5
    invoke-virtual {v0}, Ln;->h()V
    if-eqz v5, :cm_no_request
    iget-object v2, v2, Lo;->f:@connection
    if-nez v2, :cm_no_request
    invoke-virtual {v5, v3, v4}, @pipe->rearm(Landroid/hardware/usb/UsbManager;Landroid/hardware/usb/UsbDevice;)V
    :cm_no_request""")
    # complete() is dispatched on the main handler, outside recovery.state.
    anchor = '    :cond_1c\n    invoke-static {}, '+GATE+'->held()Z'
    return once(s, anchor, """    :cond_1c
    invoke-static {}, LCarMoreProjectionRecovery;->cmFinishHome()V
    invoke-static {}, @gate->held()Z""")


def activity(s):
    s = once(s, '    invoke-static {}, '+GATE+'->user()V',
             '    invoke-static {p0}, Lcom/carmore/carlife/UsbExit;->fresh(Landroid/app/Activity;)V')
    anchor = '    invoke-static {p0}, Ld71;->f(Landroid/content/Context;)V'
    # Only the confirmed exit p() gets a bounded hand-off. Keep z(), onPause
    # and navigation independent. RETURN_HOME can kill the CarLife process.
    prefix, body = s.split('.method public final p()V')
    body = once(body, anchor, """    invoke-static {p0}, LCarMoreProjectionRecovery;->cmHome(@act)V""")
    return prefix + '.method public final p()V' + body


def recovery(s):
    anchor = '    .line 38\n    sput p0, LCarMoreProjectionRecovery;->requestedMode:I'
    # A newer explicit mode choice wins over a delayed RETURN_HOME.
    s = once(s, anchor, anchor + """
    const/4 v1, 0x0
    sput-object v1, LCarMoreProjectionRecovery;->cmPending:LCarMoreProjectionRecovery;""")
    s = once(s, '# annotations', '.implements Ljava/lang/Runnable;\n\n# annotations')
    s = once(s, '# static fields', """# static fields
.field private static cmPending:LCarMoreProjectionRecovery;
.field private cmView:@act
""")
    s = once(s, '.method public static cmLeave()V\n    .locals 3', """.method public static cmLeave()V
    .locals 1
    const/4 v0, 0x0
    invoke-static {v0}, LCarMoreProjectionRecovery;->cmEnd(Z)V
    return-void
.end method

.method private static cmEnd(Z)V
    .locals 4""")
    # A failed local socket setup can leave an AOA handle with both flags false.
    s = once(s, """    iget-boolean v1, v0, Lr00;->h:Z
    if-eqz v1, :done
    :active
    sget v1, Lv00;->p:I""", """    iget-boolean v1, v0, Lr00;->h:Z
    if-nez v1, :active
    sget v1, Lv00;->p:I
    const/4 v2, 0x2
    if-ne v1, v2, :done
    invoke-static {}, Lo;->j()Lo;
    move-result-object v2
    iget-object v2, v2, Lo;->f:@connection
    if-eqz v2, :done
    :active
    sget v1, Lv00;->p:I
    const/4 v2, 0x2
    if-ne v1, v2, :cm_stop
    invoke-static {}, Lo;->j()Lo;
    move-result-object v2
    iget-object v2, v2, Lo;->f:@connection
    invoke-static {v2, p0}, @pipe->manual(@connectionZ)V
    :cm_stop""")
    s = once(s, '    const-string v1, "user ended projection; automatic reconnect paused"', """    if-eqz p0, :cm_exit
    const-string v1, "USB closing previous session for button retry"
    goto :cm_report
    :cm_exit
    const-string v1, "user ended projection; automatic reconnect paused"
    :cm_report""")
    return s + """
# Caller is ac1.onClick only. No extra scanner or second cleanup executor.
.method public static cmRetryWired()Z
    .locals 3
    const/4 v2, 0x1
    sget v0, Lv00;->p:I
    const/4 v1, 0x2
    if-ne v0, v1, :original
    sget-object v0, LCarMoreProjectionRecovery;->cmPending:LCarMoreProjectionRecovery;
    if-nez v0, :handled
    invoke-static {}, Landroid/os/SystemClock;->elapsedRealtime()J
    move-result-wide v0
    invoke-static {v0, v1}, @gate->retryClick(J)Z
    move-result v0
    if-eqz v0, :handled
    sget-object v0, @act->P1:@act
    if-eqz v0, :original
    const-string v1, "正在重新连接有线 CarLife"
    const/4 v2, 0x0
    invoke-static {v0, v1, v2}, Landroid/widget/Toast;->makeText(Landroid/content/Context;Ljava/lang/CharSequence;I)Landroid/widget/Toast;
    move-result-object v0
    invoke-virtual {v0}, Landroid/widget/Toast;->show()V
    const-string v0, "USB button retry"
    invoke-static {v0}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    invoke-static {}, LCarMoreProjectionRecovery;->isCleaning()Z
    move-result v0
    if-nez v0, :original
    invoke-static {}, Lo;->j()Lo;
    move-result-object v0
    iget-object v0, v0, Lo;->f:@connection
    if-nez v0, :cm_bound
    invoke-static {}, LCarMoreAoaStartup;->signalChange()V
    goto :original
    :cm_bound
    const/4 v2, 0x1
    invoke-static {v2}, LCarMoreProjectionRecovery;->cmEnd(Z)V
    invoke-static {}, @gate->user()V
    invoke-static {}, Lv00;->a()Lv00;
    move-result-object v0
    const/4 v1, 0x0
    invoke-virtual {v0, v1}, Lv00;->k(I)V
    :handled
    const/4 v0, 0x1
    return v0
    :original
    const/4 v0, 0x0
    return v0
.end method

# Main thread only. Cleanup completion and the timeout race by object identity.
.method public static cmHome(@act)V
    .locals 4
    sget v0, Lv00;->p:I
    const/4 v1, 0x2
    if-ne v0, v1, :direct
    sget-boolean v0, LCarMoreProjectionRecovery;->cleaning:Z
    if-eqz v0, :direct
    new-instance v0, LCarMoreProjectionRecovery;
    invoke-direct {v0}, LCarMoreProjectionRecovery;-><init>()V
    iput-object p0, v0, LCarMoreProjectionRecovery;->cmView:@act
    sput-object v0, LCarMoreProjectionRecovery;->cmPending:LCarMoreProjectionRecovery;
    new-instance v1, Landroid/os/Handler;
    invoke-static {}, Landroid/os/Looper;->getMainLooper()Landroid/os/Looper;
    move-result-object v2
    invoke-direct {v1, v2}, Landroid/os/Handler;-><init>(Landroid/os/Looper;)V
    const-wide/16 v2, 0x708
    invoke-virtual {v1, v0, v2, v3}, Landroid/os/Handler;->postDelayed(Ljava/lang/Runnable;J)Z
    move-result v1
    if-nez v1, :done
    invoke-virtual {v0}, LCarMoreProjectionRecovery;->run()V
    return-void
    :direct
    invoke-static {p0}, Ld71;->f(Landroid/content/Context;)V
    :done
    return-void
.end method

.method public static cmFinishHome()V
    .locals 1
    sget-object v0, LCarMoreProjectionRecovery;->cmPending:LCarMoreProjectionRecovery;
    if-eqz v0, :done
    invoke-virtual {v0}, LCarMoreProjectionRecovery;->run()V
    :done
    return-void
.end method

.method public final run()V
    .locals 2
    sget-object v0, LCarMoreProjectionRecovery;->cmPending:LCarMoreProjectionRecovery;
    if-ne v0, p0, :done
    const/4 v0, 0x0
    sput-object v0, LCarMoreProjectionRecovery;->cmPending:LCarMoreProjectionRecovery;
    iget-object v1, p0, LCarMoreProjectionRecovery;->cmView:@act
    iput-object v0, p0, LCarMoreProjectionRecovery;->cmView:@act
    if-eqz v1, :done
    sget-object v0, @act->P1:@act
    if-ne v1, v0, :done
    invoke-virtual {v1}, Landroid/app/Activity;->isFinishing()Z
    move-result v0
    if-nez v0, :done
    sget-boolean v0, LCarMoreProjectionRecovery;->cleaning:Z
    if-eqz v0, :home
    const-string v0, "USB exit timed out waiting for cleanup"
    invoke-static {v0}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    :home
    invoke-static {v1}, Ld71;->f(Landroid/content/Context;)V
    :done
    return-void
.end method
"""


def patch(root: Path) -> set:
    edits = {'l': reader, 'k': scanner, REC: recovery, REC+'$Cleanup': cleanup,
             ACT: activity, USB: attach, 'CarMoreAoaTransport': validator}
    replacements = {'@pipe': PIPE, '@gate': GATE, '@connection': CONNECTION, '@act': 'L'+ACT+';'}
    for name, edit in edits.items():
        path = root / (name + '.smali')
        text = edit(path.read_text())
        for key, value in replacements.items():
            text = text.replace(key, value)
        path.write_text(text)
    return {name+'.smali' for name in edits}
