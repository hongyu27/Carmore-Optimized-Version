"""CarLife menu-only one-shot AP choice. Apply after the legacy/P1 dock hooks."""
from pathlib import Path
try:
    from .integrate import method, replace
except ImportError:
    from integrate import method, replace

BRIDGE = """
.method public static offer140(Landroid/view/View$OnClickListener;Landroid/view/View;)Z
    .locals 3
    invoke-virtual {p1}, Landroid/view/View;->getId()I
    move-result v0
    const v1, 0x7f0a00e9
    if-ne v0, v1, :other
    invoke-virtual {p1}, Landroid/view/View;->getContext()Landroid/content/Context;
    move-result-object v0
    invoke-static {v0}, LCarMoreAndroidHotspotPreference;->enabled(Landroid/content/Context;)Z
    move-result v2
    invoke-static {}, Lcom/carmore/carlife/WirelessPrompt;->click()J
    move-result-wide v0
    invoke-static {p0, p1, v0, v1, v2}, Lcom/carmore/p1/Hotspot140;->choose(Landroid/view/View$OnClickListener;Landroid/view/View;JZ)Z
    move-result v0
    return v0
    :other
    const/4 v0, 0x0
    return v0
.end method

# Held is the listen-only help screen. Starting the AP here never grants
# projection permission. The stock pending-id and accept path are untouched.
.method private static allowed140()Z
    .locals 2
    invoke-static {}, Lcom/carmore/p1/Hotspot140;->available()Z
    move-result v0
    if-eqz v0, :no
    sget v0, Lv00;->p:I
    const/4 v1, 0x5
    if-ne v0, v1, :no
    invoke-static {}, Lwk2;->c()Lwk2;
    move-result-object v0
    iget-boolean v0, v0, Lwk2;->a:Z
    if-eqz v0, :no
    invoke-static {}, Lcom/carmore/carlife/WirelessExit;->held()Z
    move-result v0
    if-eqz v0, :normal
    invoke-static {}, Lcom/carmore/carlife/WirelessExit;->pending()Z
    move-result v0
    if-nez v0, :no
    const/4 v0, 0x1
    return v0
    :normal
    invoke-static {}, LCarMoreProjectionRecovery;->canAcceptLink()Z
    move-result v0
    return v0
    :no
    const/4 v0, 0x0
    return v0
.end method

# Explicitly confirmed regular Wi-Fi changes only. Stock automatic workers
# continue to preserve the current network, as does the current-network button.
.method private client140(Landroid/content/Context;)Z
    .locals 1
    iget-boolean v0, p0, LCarMoreAndroidHotspot;->once140:Z
    if-eqz v0, :preserve
    const/4 v0, 0x0
    return v0
    :preserve
    invoke-static {p1}, LCarMoreAndroidHotspot;->hasClientNetwork(Landroid/content/Context;)Z
    move-result v0
    return v0
.end method

# The token is consumed before this monitor is taken. No delayed retries and
# no write to preferences; recovery still passes through the original gate.
.method public static manual140()V
    .locals 6
    invoke-static {}, Lcom/carmore/p1/Hotspot140;->take()Landroid/content/Context;
    move-result-object v1
    if-eqz v1, :done
    invoke-static {}, LCarMoreAndroidHotspot;->allowed140()Z
    move-result v0
    if-eqz v0, :busy
    const-class v0, LCarMoreAndroidHotspot;
    monitor-enter v0
    :begin
    sget-object v2, LCarMoreAndroidHotspot;->worker:LCarMoreAndroidHotspot;
    if-nez v2, :occupied
    invoke-static {}, Landroid/os/SystemClock;->elapsedRealtime()J
    move-result-wide v2
    sget-wide v4, LCarMoreAndroidHotspot;->nextAttempt:J
    cmp-long v3, v2, v4
    if-ltz v3, :occupied
    new-instance v2, LCarMoreAndroidHotspot;
    const/4 v3, 0x0
    invoke-direct {v2, v1, v3}, LCarMoreAndroidHotspot;-><init>(Landroid/content/Context;Z)V
    const/4 v3, 0x1
    iput-boolean v3, v2, LCarMoreAndroidHotspot;->once140:Z
    sput-object v2, LCarMoreAndroidHotspot;->worker:LCarMoreAndroidHotspot;
    :launch
    invoke-virtual {v2}, LCarMoreAndroidHotspot;->start()V
    :launched
    .catch Ljava/lang/RuntimeException; {:launch .. :launched} :failed
    monitor-exit v0
    :done
    return-void
    :failed
    move-exception v2
    const/4 v2, 0x0
    sput-object v2, LCarMoreAndroidHotspot;->worker:LCarMoreAndroidHotspot;
    :occupied
    monitor-exit v0
    :end
    .catchall {:begin .. :end} :error
    :busy
    invoke-static {}, Lcom/carmore/p1/Hotspot140;->busy()V
    return-void
    :error
    move-exception v1
    monitor-exit v0
    throw v1
.end method
"""

def dock(body):
    original = '    invoke-static {p1}, Lcom/carmore/p1/Manual;->dock(Landroid/view/View;)Z'
    body = replace(body, original, """    invoke-static {p0, p1}, LCarMoreAndroidHotspot;->offer140(Landroid/view/View$OnClickListener;Landroid/view/View;)Z
    move-result v0
    if-eqz v0, :native140
    return-void
    :native140
"""+original)
    listener = '    invoke-virtual {p0, p1, v1}, Lac1;->J(IZ)V'
    return replace(body, listener, listener+"""
    invoke-static {}, LCarMoreAndroidHotspot;->manual140()V""")

def guard(body):
    pref = """    invoke-static {v0}, LCarMoreAndroidHotspotPreference;->enabled(Landroid/content/Context;)Z

    move-result v0"""
    return replace(body, pref, """    iget-boolean v2, p0, LCarMoreAndroidHotspot;->once140:Z
    if-eqz v2, :auto140
    invoke-static {}, LCarMoreAndroidHotspot;->allowed140()Z
    move-result v0
    goto :checked140
    :auto140
"""+pref+"""
    :checked140""")

def start(body):
    # Immediately before the first client-network decision, after the initial
    # AP status settles. Recheck cancellation and ownership after the P2P query.
    first = '    invoke-static {v5}, LCarMoreAndroidHotspot;->hasClientNetwork(Landroid/content/Context;)Z'
    body = replace(body, first, """    iget-boolean v9, p0, LCarMoreAndroidHotspot;->once140:Z
    if-eqz v9, :network140
    invoke-static {v5}, Lcom/carmore/p1/Hotspot140;->preflight(Landroid/content/Context;)Z
    move-result v9
    if-eqz v9, :aborted140
    invoke-direct {p0}, LCarMoreAndroidHotspot;->shouldStart()Z
    move-result v9
    if-nez v9, :network140
    :aborted140
    return-void
    :network140
"""+first)
    for reg in ('v5','v9','v0'):
        body = replace(body, 'invoke-static {'+reg+'}, LCarMoreAndroidHotspot;->hasClientNetwork(Landroid/content/Context;)Z',
                       'invoke-direct {p0, '+reg+'}, LCarMoreAndroidHotspot;->client140(Landroid/content/Context;)Z')
    wait = '    invoke-direct {p0}, LCarMoreAndroidHotspot;->waitForHotspot()V'
    return replace(body, wait, wait+"""
    iget-boolean v0, p0, LCarMoreAndroidHotspot;->once140:Z
    if-eqz v0, :return140
    invoke-static {}, Lcom/carmore/p1/Hotspot140;->started()V
    :return140""")

def failure(body):
    silent = '    iget-boolean v0, p0, LCarMoreAndroidHotspot;->silent:Z'
    return replace(body, silent, """    iget-boolean v0, p0, LCarMoreAndroidHotspot;->once140:Z
    if-eqz v0, :notice140
    invoke-static {}, Lcom/carmore/p1/Hotspot140;->failed()V
    :notice140
"""+silent)

def apply(root):
    ac = Path(root)/'ac1.smali'
    ap = Path(root)/'CarMoreAndroidHotspot.smali'
    click = method(ac.read_text(),' onClick(Landroid/view/View;)V',dock)
    body = replace(ap.read_text(),'# instance fields','# instance fields\n.field private once140:Z')
    body = method(body, ' shouldStart()Z',guard)
    body = method(body, ' startSavedHotspot()V',start)
    body = method(body, ' showFailure(Ljava/lang/String;)V',failure)
    ap.write_text(body+BRIDGE)
    ac.write_text(click)
    return {ac.stem,ap.stem}
