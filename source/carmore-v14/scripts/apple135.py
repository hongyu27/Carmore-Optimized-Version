"""Incremental wired recovery and bounded observations on the verified P1.9 DEX."""
from pathlib import Path
from integrate import replace,method
from apple134 import APP,HOST,LISTENER,sha,expand as stock_expand
import air135
POLICY=APP+'UsbRecovery135.smali'
def expand(s):
    return stock_expand(s).replace('@R','Lcom/carmore/app/UsbRecovery135;').replace('@N','Lcom/carmore/app/UsbNode;')

def host(s):
    assert sha(s.encode())=='cab5bc6408737ee1acc59d2fcbaa5446dd4de08f86280cb4a378b06321f6f9e3'
    a='.field private retryAttempts:I'
    s=replace(s,a,expand('.field private p135Limited:Z\n\n.field private p135Usb:@R\n\n.field private p135Reopen:Z\n\n'+a))
    def edit(sig,anchor,before='',after=''):
        nonlocal s
        def patch(m):
            a=expand(anchor)
            return replace(m,a,expand(before)+a+expand(after))
        s=method(s,' '+sig+'(',patch)

    # The existing callback runs only for the generation that remained connected for 15 s.
    edit('access$setRetryAttempts$p','    .registers 2',after='\n'.join([
         '', '    iget-object p1, p0, @H->p135Usb:@R',
         '    if-eqz p1, :unrendered',
         '    invoke-virtual {p1}, @R->displayed()Z',
         '    move-result p1',
         '    if-nez p1, :rendered',
         '    :unrendered', '    return-void',
         '    :rendered', '    const/4 p1, 0x0']))
    edit('access$setRetryAttempts$p','    iput p1, p0, @H->retryAttempts:I',
         after='\n    invoke-direct {p0}, @H->p135Stable()V')
    edit('onCreate$lambda$9','    iput v0, p0, @H->retryAttempts:I',
         after='\n    invoke-direct {p0}, @H->p135Stable()V')
    edit('p134GrantStep','    iput-object v0, p0, @H->p134Grant:@G',
         after='\n    invoke-direct {p0}, @H->p135Bind()V')
    # Only a positive original gate result can reach this fixed-category log.
    edit('p134Bringup','    if-ltz v0, :cond_6a',after='''
    invoke-static {v1, v2}, @R->category(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;
    move-result-object v0
    invoke-direct {p0, v0}, @H->p134Log(Ljava/lang/String;)V''')
    # Capture the reason before Kotlin reuses p1 in building the diagnostic.
    edit('recoverWired','    :cond_2b\n',after='    move-object v8, p1\n')
    edit('recoverWired','    :cond_60\n',after='''    invoke-direct {p0, v8}, @H->p135Dispatch(Ljava/lang/String;)Z
    move-result v1
    if-nez v1, :cond_72
''')
    # Close callbacks can precede hardware removal. Record actual absence
    # during a pending ordinary retry; keep strict 134 grant matching intact.
    edit('onUsbDetached','    iget-object v0, p0, @H->activeTransport:@T',
         before='    invoke-direct {p0}, @H->p135Missing()V\n')
    edit('startGraceTimer','    :cond_8\n',after='    invoke-direct {p0}, @H->p135Missing()V\n')
    edit('onUsbAttached','    if-nez v0, :cond_26',after='\n    invoke-direct {p0}, @H->p135Wake()V')
    edit('onUsbAttached','    iput v0, p0, @H->retryAttempts:I',
         before='''    invoke-direct {p0}, @H->p135PermitAttach()Z
    move-result v1
    if-eqz v1, :cond_66
''')
    edit('onNewIntent','    .line 116\n    if-eqz p1, :cond_79',before='''    if-nez p1, :continue135
    iget-boolean v0, p0, @H->p135Limited:Z
    if-nez v0, :cond_ab
    iget-object v0, p0, @H->activeTransport:@T
    sget-object v2, @T->H5:@T
    if-ne v0, v2, :cond_79
    iget-object v0, p0, @H->state:@S
    sget-object v2, @S->STARTING:@S
    if-eq v0, v2, :cond_ab
    :continue135
''')
    edit('startSession','    iput-object v7, v5, @H->activeTransport:@T',
         after='\n    invoke-direct {v5, v7}, @H->p135Starting(@T)V')
    edit('startGraceTimer$lambda$72','    :cond_41\n',
         after='    invoke-direct {p0}, @H->p135Rescan()Z\n')
    # Even when no second attach broadcast is sent, resample the list at timer expiry.
    edit('p134Resume','    :cond_2f\n',after='    invoke-direct {p0}, @H->p135Rescan()Z\n')
    edit('p134Resume','    invoke-direct {p0, v0}, @H->p134Continue(Z)V',
         before='    iput-boolean v0, p0, @H->p135Reopen:Z\n',
         after='\n    const/4 v0, 0x0\n    iput-boolean v0, p0, @H->p135Reopen:Z')
    # Keep the original teardown checks on wired timer entry even when the
    # new attempt is uncharged or the device changed. No flag leaks to USB launches.
    edit('startSession','    if-gtz v8, :cond_a3',after='''
    iget-boolean v8, v5, @H->p135Reopen:Z
    if-nez v8, :cond_a3''')
    return s+'\n'+expand(Path('apple/wired135.smali').read_text())

def listener(s):
    assert sha(s.encode())=='4cb91d6ae51e73757b4a90acc4a264dd9376c3470a41f636e3754db4758103b5'
    anchor='    if-eqz p1, :cond_55'
    guarded=expand('''    if-nez p1, :wireless135
    invoke-static {p0}, @H->p135Frame(@H)V
    goto :cond_55
    :wireless135''')
    s=method(s,' onVideoFrameRendered$lambda$10(',lambda m:replace(m,anchor,guarded))
    # The first frame may have been delivered to the listener before session_active.
    # Reuse the original wired-only latch and recheck host state. p135Frame is idempotent.
    latched='    if-lez p1, :cond_147'
    return method(s,' onSessionActive$lambda$7(',lambda m:replace(m,latched,
        latched+expand('\n    invoke-static {p0}, @H->p135Frame(@H)V')))
PATCHES={HOST:host,LISTENER:listener,**air135.PATCHES}
