"""Use the existing offer, request id, user approval and recovery dispatch path."""
from integrate import method, replace

PEER='Lcom/carmore/p1/HotspotPeer142;'
def listener(b):
    anchor='    invoke-static {}, Lcom/carmore/carlife/WirelessExit;->held()Z'
    b=replace(b,anchor,'''    # Direct sessions with no listener have already branched past this code.
    # Treat an unmanaged UDP search exactly as a new request. This temporary
    # hold is in memory only. Never alter an existing stop, grant or projection.
    invoke-static {}, Lcom/carmore/carlife/WirelessExit;->managed()Z
    move-result v0
    if-nez v0, :review142
    invoke-static {}, Lcom/carmore/p1/HotspotPeer142;->review()Z
    move-result v0
    if-eqz v0, :review142
    invoke-static {}, LCarMoreProjectionRecovery;->canAcceptLink()Z
    move-result v0
    if-eqz v0, :cond_6d
    invoke-static {}, Lcom/carmore/p1/Legacy;->idle()Z
    move-result v0
    if-eqz v0, :cond_6d
    const/4 v0, 0
    invoke-static {v0, v0}, Lcom/carmore/carlife/WirelessExit;->pause(Landroid/content/Context;Ljava/lang/String;)V
    invoke-static {}, Lcom/carmore/carlife/WirelessExit;->switchAway()V
    :review142
'''+anchor)
    anchor='    const-string v0, "wireless request pending; waiting for confirmation"'
    b=replace(b,anchor,'    invoke-static {p1, p2}, '+PEER+'->offer(Ljava/lang/Object;Ljava/lang/String;)V\n'+anchor)
    anchor='    sput-object p2, Lv00;->q:Ljava/lang/String;'
    return replace(b,anchor,'    invoke-static {p1, p2}, '+PEER+'->claim(Ljava/lang/Object;Ljava/lang/String;)V\n'+anchor)

def apply(root):
    v=root/'v00.smali'
    v.write_text(method(v.read_text(),' beginWifiProjection(Lvk2;',listener))
    rec=root/'CarMoreProjectionRecovery.smali'
    s=rec.read_text()
    anchor='    invoke-static {}, LCarMoreProjectionRecovery;->cmResetPhoneExit()V'
    s=method(s,' cmRetryWireless()Z',lambda b:replace(b,anchor,'    invoke-static {v0, v1, v2}, '+PEER+'->click(JI)V\n'+anchor))
    anchor='    invoke-static {v3, v2}, Lcom/carmore/carlife/WirelessExit;->pause(Landroid/content/Context;Ljava/lang/String;)V'
    s=method(s,' cmStopWireless()V',lambda b:replace(b,anchor,'    invoke-static {}, '+PEER+'->stop()V\n'+anchor))
    anchor='    invoke-static {p0}, Lcom/carmore/p1/Manual;->video(Ljava/util/concurrent/CountDownLatch;)V'
    rec.write_text(replace(s,anchor,anchor+'\n    invoke-static {p0}, '+PEER+'->video(Ljava/util/concurrent/CountDownLatch;)V'))
    frame=root/'com/carmore/carlife/FirstFrame.smali'
    anchor='    invoke-static {}, Lcom/carmore/p1/Manual;->frame()V'
    frame.write_text(replace(frame.read_text(),anchor,anchor+'\n    invoke-static {}, '+PEER+'->frame()V'))
    return {'v00','CarMoreProjectionRecovery','com/carmore/carlife/FirstFrame'}
