"""Build 138 on the pinned standalone 137 engine; no U011 edits."""
from apple134 import APP, HOST, H, S, T, sha
from integrate import replace, method
import ncm138

CONTROL = ncm138.CONTROLLER
BONJOUR = 'com/carmore/shaded/zn.smali'
Z = 'Lcom/carmore/shaded/zn;'
P = ncm138.P
R = 'Lcom/carmore/app/Release138;'
EXTRA = {APP+n+'.smali' for n in ('Release138','Release138$Peer','Ncm138')}

def host(s):
    assert sha(s.encode())=='9b6b98b3d0e13b38a2101ac8abfdb150be66036541922167c1f06c8a08b58861'
    # Do not start any release before the final ownership, device and permission checks.
    close='    invoke-direct {p0}, '+H+'->closeSessionOnly()V'
    s=method(s, ' p136Tick(', lambda m:replace(m,close,f'''    iget-object v0, p0, {H}->state:{S}
    sget-object v1, {S}->CONNECTED:{S}
    if-ne v0, v1, :close138
    iget-object v0, p0, {H}->controller:{P}
    if-eqz v0, :close138
    invoke-virtual {{v0}}, {P}->mark138()V
    :close138
'''+close))
    # v9, v10 are scratch values before the first settle calculation. The old
    # awaitClosed result, timeouts, cancellation and target rechecks stay intact.
    def wait(m):
        anchor='    invoke-virtual {v0, v7, v8}, '+P+'->g3(J)Z'
        m=replace(m,anchor,f'''    const/4 v9, 0x0
    sget-object v10, {T}->H5:{T}
    if-ne v2, v10, :await138
    iget-object v9, v0, {P}->release138:{R}
    if-eqz v9, :await138
    invoke-static {{v9}}, {R}->begin({R}){R}
    move-result-object v9
    :await138
'''+anchor)
        anchor='    .line 26\n    if-eqz v0, :cond_1c'
        return replace(m,anchor,f'''    if-eqz v9, :after138
    invoke-static {{v9, v0}}, {R}->end({R}Z)V
    :after138
'''+anchor)
    return method(s,' startSession$lambda$41(',wait)

def controller(s):
    assert sha(s.encode())=='63761b8174d73ec18720fff024cf334ce4cd8596f0f87a004c218ef24e8fede8'
    anchor='.field private volatile T6:'+Z
    s=replace(s,anchor,'.field public volatile release138:'+R+'\n\n'+anchor)
    # The original controller has removed this specific Bonjour from its fields.
    # Only propagate the token to the locally captured instance.
    anchor='    const-string v4, "Bonjour"'
    s=method(s,' L3(',lambda m:replace(m,anchor,f'''    iget-object v4, p0, {P}->release138:{R}
    if-eqz v4, :normal138
    iput-object v4, v2, {Z}->release138:{R}
    :normal138
'''+anchor))
    anchor='    const-string v0, "CONNECTION_DIAGNOSTIC attempt="'
    s=method(s,' W3(',lambda m:replace(m,anchor,f'''    iget-object v0, p0, {P}->release138:{R}
    if-eqz v0, :original138
    invoke-virtual {{v0, p1}}, {R}->diagnostic(Ljava/lang/String;)V
    :original138
'''+anchor))
    return s+f'''
.method public final mark138()V
    .locals 1
    iget-object v0, p0, {P}->S5:Landroid/content/Context;
    invoke-static {{v0}}, {R}->arm(Landroid/content/Context;){R}
    move-result-object v0
    iput-object v0, p0, {P}->release138:{R}
    return-void
.end method
'''

def bonjour(s):
    assert sha(s.encode())=='76f17f263d849767711fc2deba78a1577bcea0f6dbec27b2d7a421e1ebcf23a5'
    anchor='.field private volatile U5:Ljava/lang/String;'
    s=replace(s,anchor,'.field public volatile release138:'+R+'\n\n'+anchor)
    # Outside lifecycleLock, v2 = detached snapshot, v3 = worker to join.
    # False falls through to the original serial iterator. Success continues
    # with the same worker join, hotspot cleanup and AirPlay detach as before.
    anchor='    invoke-interface {v2}, Ljava/lang/Iterable;->iterator()Ljava/util/Iterator;'
    return method(s,' close(',lambda m:replace(m,anchor,f'''    iget-object v0, p0, {Z}->release138:{R}
    if-eqz v0, :serial138
    iget-object v1, p0, {Z}->T5:Ljava/util/List;
    invoke-virtual {{v0, v2, v1}}, {R}->pair(Ljava/util/List;Ljava/util/List;)Z
    move-result v0
    if-nez v0, :cond_81
    :serial138
'''+anchor))

PATCHES={HOST:host, CONTROL:controller, BONJOUR:bonjour}
