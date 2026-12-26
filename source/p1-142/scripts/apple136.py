"""Patch only the verified independent 135 engine. Never compile U011 into P1."""
from pathlib import Path
from integrate import replace,method
from apple134 import APP,HOST,sha,expand as stock_expand
import ncm136
EXTRA={APP+x+'.smali' for x in ('UsbPriority136','Ncm136')}
def expand(s):
    return stock_expand(s).replace('@P','Lcom/carmore/app/UsbPriority136;')

def host(s):
    assert sha(s.encode())=='bc33913901f92f4b0d3e875b616eb98cf7a1ab052e0f90b79f288d1c5017c512'
    a='.field private retryAttempts:I'
    s=replace(s,a,expand('.field private p136Usb:@P\n\n'+a))
    def edit(sig,old,new):
        nonlocal s
        s=method(s,' '+sig+'(',lambda m:replace(m,expand(old),expand(new)))
    def after(sig,anchor,code):
        edit(sig,anchor,anchor+'\n    '+code)
    after('startSession','    iput-object v1, v5, @H->state:@S','invoke-direct {v5}, @H->p136Arm()V')
    after('adoptHeldSession','    iput-object v3, p0, @H->state:@S','invoke-direct {p0}, @H->p136Arm()V')
    for name in ('closeSessionOnly','onDestroy'):
        after(name,'    .registers 5','invoke-direct {p0}, @H->p136Stop()V')
    after('holdSessionAndFinish','    iput-boolean v0, p0, @H->backgroundHold:Z','invoke-direct {p0}, @H->p136Stop()V')
    # Wireless attach is just a hint. Preserve all wired checks and retries.
    edit('onUsbAttached','    invoke-direct {p0}, @H->closeSessionOnly()V',
         '    invoke-direct {p0}, @H->p136Arm()V\n    return-void')
    # Even an early intent preceding enumeration should accelerate the next scan.
    after('onNewIntent','    .line 110\n    if-eqz p1, :cond_8b','''iget-object v0, p0, @H->activeTransport:@T
    sget-object v2, @T->I5:@T
    if-ne v0, v2, :legacy136
    invoke-direct {p0}, @H->p136Arm()V
    return-void
    :legacy136''')
    # Ordinary absent after retry already waited 1.5s. Initial detached/absent
    # has no prior wait. Never extend the separate 10s mode-switch watchdog.
    edit('p134Grace','usb retry134 absent grace_ms=3000','usb priority136 absent grace_ms=4000')
    edit('startGraceTimer','    .registers 4','    .registers 6')
    after('startGraceTimer','    :cond_8','''const-string v0, "usb settling"
    invoke-virtual {v0, p1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
    move-result v0
    const-wide/16 v2, 0xfa0
    if-nez v0, :timed136
    const-string v0, "usb did not return"
    invoke-virtual {v0, p1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
    move-result v0
    const-wide/16 v2, 0xbb8
    if-nez v0, :timed136
    const-wide/16 v2, 0x157c
    const-string v0, "usb priority136 detached grace_ms=5500"
    invoke-direct {p0, v0}, @H->p134Log(Ljava/lang/String;)V
    :timed136''')
    edit('startGraceTimer','    const-wide/16 v0, 0xbb8','    move-wide v0, v2')
    return s+'\n'+expand(Path('apple/priority136.smali').read_text())

PATCHES={HOST:host,**ncm136.PATCHES}
