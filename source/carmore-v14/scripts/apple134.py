"""Build and verify the wired-only host update against the exact 133 engine."""
import hashlib, re, subprocess
from pathlib import Path
from integrate import replace, method
APP='com/carmore/app/'
HOST=APP+'EngineHostActivity.smali'
LISTENER=APP+'EngineHostActivity$createListener$1.smali'
GATE=APP+'UsbGate134.smali'
H='Lcom/carmore/app/EngineHostActivity;'
T='Lcom/carmore/shaded/mq;'
G='Lcom/carmore/app/UsbGate134;'
S='Lcom/carmore/app/EngineHostActivity$State;'
U='Lcom/carmore/shaded/cu;'
F='Lcom/carmore/shaded/kq$g;'
SOURCE='8d48772afcfad5df0bb14fe25550519cb85a61b9049191f0ce152ebbeb2e5967'
def sha(b):return hashlib.sha256(b).hexdigest()
def expand(template):
    for tag,descriptor in zip('HTGSUF',(H,T,G,S,U,F)):
        template=template.replace('@'+tag,descriptor)
    return template

def patch(s):
    assert sha(s.encode())==SOURCE
    def edit(sig,anchor,before='',after=''):
        nonlocal s
        def make(m):
            a=expand(anchor)
            return replace(m,a,expand(before)+a+expand(after))
        s=method(s,' '+sig,make)

    s=replace(s,'.field private usbStep:'+U,expand('''.field private p134Grant:@G

.field private p134Expected:@G

.field private usbStep:@U'''))
    edit('access$setUsbStep$p(', '    iput-object p1, p0, @H->usbStep:@U',after='''
    invoke-direct {p0}, @H->p134GrantStep()V''')
    edit('cancelTimers()', '    iput-object v0, p0, @H->usbWait:Ljava/lang/Runnable;',after='''
    iput-object v0, p0, @H->p134Expected:@G
    iput-object v0, p0, @H->p134Grant:@G''')
    edit('reportStatus$lambda$65(', '    :cond_236\n    if-ne v2, v3, :cond_297\n\n    if-eqz p1, :cond_297',after='''
    move-object v0, p2
    check-cast v0, @F
    invoke-direct {p0, v0}, @H->p134Bringup(@F)I
    move-result v0
    if-ltz v0, :cond_25d
    if-eqz v0, :stock134
    return-void
    :stock134''')
    # One-shot first-error repair cannot start another retry via control_ended.
    edit('recoverWired(', '    :cond_17\n',after='''    iget-object v0, p0, @H->p134Expected:@G
    if-eqz v0, :legacy134
    const-string v0, "manual_retry"
    invoke-virtual {v0, p1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
    move-result v0
    if-nez v0, :legacy134
    const-string v0, "有线连接未恢复，请确认 iPhone 已解锁并检查 USB 连接。"
    const-string v1, "usb_retry_ended"
    invoke-direct {p0, v0, v1}, @H->fail(Ljava/lang/String;Ljava/lang/String;)V
    return-void
    :legacy134
''')
    edit('scheduleReconnect$lambda$71(', '    invoke-direct {p0}, @H->closeSessionOnly()V',before='''    if-nez p1, :wireless134
    invoke-direct {p0}, @H->p134Resume()V
    return-void
    :wireless134
''')
    # One per-call parameter avoids latching a wired preference into future
    # launches. The default entry and all existing wireless callers pass false.
    def cont(m):
        assert not re.search(r'\bv4\b|\bp1\b',m)
        m=replace(m,'    .registers 5',expand('''    .locals 1
    const/4 v0, 0x0
    invoke-direct {p0, v0}, @H->p134Continue(Z)V
    return-void
.end method

.method private final p134Continue(Z)V
    .locals 4'''))
        return replace(m,'    :cond_18\n','    :cond_18\n    if-nez p1, :cond_3c\n')
    s=method(s,' continueConnection()V',cont)
    edit('startSession$lambda$41$lambda$40(', '    :cond_34\n', after='''    if-eq v2, v4, :original134
    invoke-direct {v0}, @H->p134BeforeOpen()Z
    move-result v5
    if-nez v5, :original134
    return-object v10
    :original134
''')
    # If a USB target vanishes during settling, wait for attach before
    # selecting wireless. Keep explicit manual port refresh behavior intact.
    edit('startSession$lambda$41$lambda$40(', '    if-eq v2, v5, :cond_59\n', after='''    if-eq v2, v4, :select134
    iget-object v5, v0, @H->p134Expected:@G
    if-eqz v5, :grace134
    invoke-direct {v0}, @H->p134Stop()V
    return-object v10
    :grace134
    invoke-direct {v0}, @H->p134Grace()V
    return-object v10
    :select134
''')
    # Never start another engine from delayed USB cleanup after a handoff.
    edit('startGraceTimer$lambda$72(', '    iput-object v0, p0, @H->state:@S',after='''
    invoke-direct {p0}, @H->p134Allowed()Z
    move-result v0
    if-nez v0, :active134
    invoke-direct {p0}, @H->stopKeepAliveService()V
    return-void
    :active134''')
    # An identity-bound retry must not escape into generic USB grace after a
    # new detach, nor let a replacement node enter the old controller.
    edit('startGraceTimer(', '    invoke-direct {p0}, @H->cancelTimers()V',before='''    iget-object v0, p0, @H->p134Expected:@G
    if-eqz v0, :generic134
    invoke-direct {p0}, @H->p134Stop()V
    return-void
    :generic134
''')
    edit('onUsbAttached()', '    iget-object p0, p0, @H->controller:Lcom/carmore/shaded/pp;',before='''    invoke-direct {p0}, @H->p134BeforeOpen()Z
    move-result v1
    if-nez v1, :still134
    return-void
    :still134
''')
    # Valid listed USB attachments were handled just above this point.
    # An early duplicate intent must not cancel a pending USB recovery.
    edit('onNewIntent(', '    :cond_79\n',after='''    iget-object v0, p0, @H->p134Expected:@G
    if-nez v0, :cond_9b
    iget-object v0, p0, @H->graceRunnable:Ljava/lang/Runnable;
    if-nez v0, :cond_9b
    iget-object v0, p0, @H->reconnectRunnable:Ljava/lang/Runnable;
    if-eqz v0, :launch134
    iget-boolean v0, p0, @H->wirelessRetry:Z
    if-eqz v0, :cond_9b
    :launch134
''')
    # Ignore premature attached notifications during grace. Still recheck on
    # timer expiry when Android did not publish the new node synchronously.
    edit('onUsbAttached()', '    :cond_41\n',after='''    iget-object v0, p0, @H->graceRunnable:Ljava/lang/Runnable;
    if-eqz v0, :attached134
    invoke-direct {p0}, @H->hasAppleUsbDevice()Z
    move-result v0
    if-nez v0, :attached134
    return-void
    :attached134
''')
    return s+'\n'+expand(Path('apple/wired134.smali').read_text())

def listener(s):
    assert sha(s.encode())=="f907c63682cf9cb6ddbc0df8b25c20c733c216a804b7b72d72ce438c9b981671"
    # A revoked grant can now retire the controller from the step callback.
    # Recheck the existing attempt before changing the status message or polling.
    step=expand("    invoke-static {p0, p2}, @H->access$setUsbStep$p(@H@U)V")
    again=expand("    invoke-static {p0, p1}, @H->access$isCurrent(@HI)Z")
    def guard(m):
        assert again in m and m.index(again)<m.index(step)<m.index("    :goto_53")
        return replace(m,step,step+"\n"+again+"\n    move-result v2\n    if-eqz v2, :goto_53")
    return method(s,' onConnectionStep$lambda$1(',guard)

def smali(name,*args):
    subprocess.run(['java','-Xmx1050m','-cp','tools/*','org.jf.'+name+'.Main',*args],check=True)
def dis(dex,path):
    smali('baksmali','d','--jobs','4','--api','35',dex,'-o',path)

PATCHES = {HOST: patch, LISTENER: listener}
