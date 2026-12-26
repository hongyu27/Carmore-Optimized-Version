"""Apply to the output of hotspot140. Never change WirelessExit or auto-select a peer."""
from pathlib import Path
try:
    from .integrate import method, replace
except ImportError:
    from integrate import method, replace

# Default entry is deliberately distinct from both the one-shot positive action
# and stock silent recovery. Only an explicitly confirmed one-shot worker may
# switch away from an existing client network. A held phone stays unapproved.
ENTRY = """
.method public static default141()V
    .locals 2
    invoke-static {}, Lac1;->K()I
    move-result v0
    const/4 v1, 0x1
    if-ne v0, v1, :done
    invoke-static {}, Lcom/carmore/p1/Manual;->preferred()Z
    move-result v0
    if-nez v0, :done
    invoke-static {}, Lcom/carmore/p1/Hotspot140;->entry()Landroid/content/Context;
    move-result-object v0
    if-eqz v0, :done
    invoke-static {v0}, LCarMoreAndroidHotspotPreference;->enabled(Landroid/content/Context;)Z
    move-result v1
    if-nez v1, :enabled
    const-string v1, "off"
    invoke-static {v1}, Lcom/carmore/p1/Hotspot140;->autoNote(Ljava/lang/String;)V
    return-void
    :enabled
    invoke-static {}, Lcom/carmore/carlife/WirelessExit;->held()Z
    move-result v1
    if-eqz v1, :auto
    const-string v1, "held"
    goto :launch
    :auto
    const-string v1, "auto"
    :launch
    invoke-static {v1}, Lcom/carmore/p1/Hotspot140;->autoNote(Ljava/lang/String;)V
    const/4 v1, 0x0
    invoke-static {v0, v1}, LCarMoreAndroidHotspot;->launch141(Landroid/content/Context;Z)V
    :done
    return-void
.end method
"""

def manual(body):
    # Keep the existing class monitor, worker exclusion, cancellation and cooldown.
    body=replace(body, '    if-eqz v1, :done\n    invoke-static {}, LCarMoreAndroidHotspot;->allowed140()Z',
                 '''    if-eqz v1, :done
    const/4 v0, 0x1
    invoke-static {v1, v0}, LCarMoreAndroidHotspot;->launch141(Landroid/content/Context;Z)V
    :done
    return-void
.end method

.method private static launch141(Landroid/content/Context;Z)V
    .locals 6
    move-object v1, p0
    invoke-static {}, LCarMoreAndroidHotspot;->allowed140()Z''')
    body=replace(body, '    iput-boolean v3, v2, LCarMoreAndroidHotspot;->once140:Z',
                 '''    iput-boolean p1, v2, LCarMoreAndroidHotspot;->once140:Z
    if-nez p1, :install
    iput-boolean v3, v2, LCarMoreAndroidHotspot;->defaultEntry141:Z
    :install''')
    return replace(body, '    :busy\n    invoke-static {}, Lcom/carmore/p1/Hotspot140;->busy()V',
                   '''    :busy
    if-nez p1, :manual
    const-string v1, "busy"
    invoke-static {v1}, Lcom/carmore/p1/Hotspot140;->autoNote(Ljava/lang/String;)V
    return-void
    :manual
    invoke-static {}, Lcom/carmore/p1/Hotspot140;->busy()V''')

def request(body):
    # During re-entry, wk2.h(true) is still required to arm discovery, but it
    # must not race the selected button with a second automatic hotspot start.
    return replace(body, '    :p1_stock', '''    :p1_stock
    invoke-static {}, Lcom/carmore/p1/Hotspot140;->automaticAllowed()Z
    move-result v0
    if-nez v0, :stock141
    return-void
    :stock141''')

def guard(body):
    # Recheck live USB, Direct, platform, user cancellation and settings even
    # after an asynchronous mode change, AP transition or P2P probe.
    return replace(body, '''    move-result v0
    :checked140''', '''    move-result v0
    if-eqz v0, :checked140
    invoke-static {}, Lcom/carmore/p1/Hotspot140;->automaticAllowed()Z
    move-result v0
    if-eqz v0, :checked140
    iget-boolean v2, p0, LCarMoreAndroidHotspot;->defaultEntry141:Z
    if-nez v2, :owner141
    invoke-static {}, LCarMoreProjectionRecovery;->canAcceptLink()Z
    move-result v0
    if-eqz v0, :checked140
    :owner141
    invoke-static {}, LCarMoreAndroidHotspot;->allowed140()Z
    move-result v0
    :checked140''')

def client(body):
    return replace(body, '    move-result v0\n    return v0', '''    move-result v0
    if-eqz v0, :idle141
    const-string v0, "client"
    invoke-static {v0}, Lcom/carmore/p1/Hotspot140;->autoNote(Ljava/lang/String;)V
    const/4 v0, 0x1
    :idle141
    return v0''')

def start(body):
    body=replace(body, '''    if-eq v1, v4, :cond_158''', '''    if-ne v1, v4, :disabled141
    iget-boolean v9, p0, LCarMoreAndroidHotspot;->once140:Z
    if-nez v9, :cond_158
    const-string v9, "ready"
    invoke-static {v9}, Lcom/carmore/p1/Hotspot140;->autoNote(Ljava/lang/String;)V
    return-void
    :disabled141''')
    body=replace(body, '''    if-eqz v9, :network140
    invoke-static {v5}, Lcom/carmore/p1/Hotspot140;->preflight(Landroid/content/Context;)Z''',
                 '''    if-nez v9, :check141
    invoke-direct {p0, v5}, LCarMoreAndroidHotspot;->client140(Landroid/content/Context;)Z
    move-result v9
    if-nez v9, :aborted140
    :check141
    invoke-static {v5, v9}, Lcom/carmore/p1/Hotspot140;->preflight141(Landroid/content/Context;Z)Z''')
    return replace(body, '''    if-eqz v0, :return140''', '''    if-nez v0, :manual141
    const-string v0, "started"
    invoke-static {v0}, Lcom/carmore/p1/Hotspot140;->autoNote(Ljava/lang/String;)V
    goto :return140
    :manual141''')

def failure(body):
    return replace(body, '    if-eqz v0, :notice140', '''    if-nez v0, :manual141
    const-string v0, "failed"
    invoke-static {v0}, Lcom/carmore/p1/Hotspot140;->autoNote(Ljava/lang/String;)V
    goto :notice140
    :manual141''')

def apply(root):
    ap=Path(root)/'CarMoreAndroidHotspot.smali'
    body=replace(ap.read_text(),'.field private once140:Z',
                 '.field private once140:Z\n.field private defaultEntry141:Z')
    for sig,update in [(' manual140()V',manual),(' request(Z)V',request),(' shouldStart()Z',guard),
                       (' client140(Landroid/content/Context;)Z',client),(' startSavedHotspot()V',start),
                       (' showFailure(Ljava/lang/String;)V',failure)]:
        body=method(body,sig,update)
    ap.write_text(body+ENTRY)
    return {ap.stem}
