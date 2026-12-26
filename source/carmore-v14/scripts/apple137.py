"""CarM-P1.12. Apply the unplug preference only at wired grace expiry."""
from integrate import replace, method
from apple134 import APP, HOST, sha, expand as stock_expand
SCREEN=APP+'WirelessSettingsActivity.smali'
EXTRA={APP+'UsbFallback137.smali'}
def expand(s):
    return (stock_expand(s).replace('@B','Lcom/carmore/app/UsbFallback137;')
            .replace('@R','Lcom/carmore/app/UsbRecovery135;')
            .replace('@W','Lcom/carmore/app/WirelessSettingsActivity;')
            .replace('@Q','Lcom/carmore/app/WirelessSettingsActivity$Palette;'))

def host(s):
    assert sha(s.encode())=='0834743101e382d3c31309278208ca68fe42fc940c58a5278ef3d8af4c5f7d2e'
    def patch(m):
        # The original timer already invalidated the previous session and
        # checked host ownership. Keep the original USB-present destination.
        start='    .line 29\n    if-nez v0, :cond_41'
        # v1 denotes home (0), wireless (1), or wait for USB (2).
        m=replace(m,'    .registers 3','    .registers 4')
        m=replace(m,start,start+expand("""
    invoke-static {p0}, @B->enabled(Landroid/content/Context;)Z
    move-result v1
    if-eqz v1, :check137"""))
        test='    .line 41\n    if-eqz v0, :cond_35'
        return replace(m,test,expand("""    .line 41
    if-nez v0, :check137
    const/4 v1, 0x2
    :check137
    invoke-static {p0}, @R->confirmedEmpty(Landroid/content/Context;)Z
    move-result v2
    invoke-direct {p0}, @H->p134Allowed()Z
    move-result v0
    if-nez v0, :owned137
    invoke-direct {p0}, @H->stopKeepAliveService()V
    return-void
    :owned137
    invoke-direct {p0}, @H->hasAppleUsbDevice()Z
    move-result v0
    if-nez v0, :cond_41
    if-eqz v2, :unknown137
    invoke-static {p0}, @R->confirmedEmpty(Landroid/content/Context;)Z
    move-result v0
    if-nez v0, :absent137
    :unknown137
    invoke-direct {p0}, @H->hasAppleUsbDevice()Z
    move-result v0
    if-nez v0, :cond_41
    const-string v0, "usb fallback137 action=wait reason=list_unconfirmed"
    invoke-direct {p0, v0}, @H->p134Log(Ljava/lang/String;)V
    goto :cond_35
    :absent137
    if-nez v1, :auto137
    const-string v0, "usb fallback137 action=home"
    invoke-direct {p0, v0}, @H->p134Log(Ljava/lang/String;)V
    invoke-direct {p0}, @H->manualDisconnectAndFinish()V
    return-void
    :auto137
    const/4 v0, 0x1
    if-eq v1, v0, :wireless137
    const-string v0, "usb fallback137 action=wait reason=wireless_disabled"
    invoke-direct {p0, v0}, @H->p134Log(Ljava/lang/String;)V
    goto :cond_35
    :wireless137
    const-string v0, "usb fallback137 action=wireless"
    invoke-direct {p0, v0}, @H->p134Log(Ljava/lang/String;)V"""))
    return method(s,' startGraceTimer$lambda$72(',patch)

def screen(s):
    assert sha(s.encode())=='17581659b47ca5a4fc4c37e0f55705167073ded814529f9284e51b4e46233b81'
    # Immediately after the master switch, inside its existing scroll layout.
    anchor='    .line 310\n    invoke-virtual {v2, v0}, Landroid/view/ViewGroup;->addView(Landroid/view/View;)V'
    s=method(s,' onCreate(',lambda m:replace(m,anchor,anchor+expand("""
    invoke-direct {v1, v2}, @W->p137AddFallback(Landroid/widget/LinearLayout;)V""")))
    return s+expand("""
.method private final p137AddFallback(Landroid/widget/LinearLayout;)V
    .locals 4
    invoke-direct {p0}, @W->card()Landroid/widget/LinearLayout;
    move-result-object v0
    new-instance v1, Landroid/widget/Switch;
    invoke-direct {v1, p0}, Landroid/widget/Switch;-><init>(Landroid/content/Context;)V
    sget-object v2, @B->TITLE:Ljava/lang/String;
    invoke-direct {p0, v2, v1}, @W->labelRow(Ljava/lang/String;Landroid/view/View;)Landroid/view/View;
    move-result-object v2
    iget-object v3, p0, @W->theme:@Q
    invoke-virtual {v3}, @Q->getSecondary()I
    move-result v3
    invoke-static {v0, v2, v1, v3}, @B->bind(Landroid/widget/LinearLayout;Landroid/view/View;Landroid/widget/Switch;I)V
    invoke-virtual {p1, v0}, Landroid/view/ViewGroup;->addView(Landroid/view/View;)V
    return-void
.end method
""")

PATCHES={HOST:host,SCREEN:screen}
