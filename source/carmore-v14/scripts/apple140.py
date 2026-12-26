"""Trial an alternative automatic channel on B9560. No new radio operation."""
from apple134 import APP, sha
from integrate import replace, method
CONTROL='com/carmore/shaded/ok1.smali'
MANAGER='com/carmore/shaded/mm2.smali'
SETTINGS=APP+'WirelessSettingsActivity.smali'
EXTRA={APP+n+'.smali' for n in ('Channel140','Scan140','Scan140$$ExternalSyntheticBackportWithForwarding0')}

def startup(s):
    assert sha(s.encode())=='6c535cb8f3b15682be676a0465a75bdfa2f48fddb0ae09eb524c3e17ac635ee0'
    # The original plan is complete. v2..5 still hold remembered, channel,
    # bandRequests and fiveGhz. p1 is the station alignment frequency.
    anchor='    .line 30\n    invoke-interface {v1}, Ljava/lang/Iterable;->iterator()Ljava/util/Iterator;'
    patch="""    move-object/from16 v0, p1
    if-nez v0, :skip140
    if-nez v2, :skip140
    if-nez v3, :skip140
    if-nez v4, :skip140
    if-eqz v5, :skip140
    const/4 v0, 0x1
    goto :policy140
    :skip140
    const/4 v0, 0x0
    :policy140
    invoke-static {v6, v1, v0}, Lcom/carmore/shaded/mm2;->order140(Lcom/carmore/shaded/ug0;Ljava/util/List;Z)Ljava/util/List;
    move-result-object v1

"""
    return method(s,' b(Ljava/lang/Integer;',lambda b:replace(b,anchor,patch+anchor))

def manager(s):
    assert sha(s.encode())=='6a418c467ef2463f65bf886316b2999e71ce1b5e2f0a25ccbf690b6c25dcf64e'
    # Publish start/end in the manager's own lock order. Both are async,
    # and ownership is tied to this exact manager instance.
    anchor='    :cond_12\n    iget-object v2, p0, Lcom/carmore/shaded/mm2;->R5:Lcom/carmore/shaded/jg0;'
    s=method(s,' onCarPlayConfirmed()V',lambda b:replace(b,anchor,"""    :cond_12
    invoke-static {p0}, Lcom/carmore/app/Channel140;->confirm(Ljava/lang/Object;)V
    iget-object v2, p0, Lcom/carmore/shaded/mm2;->J5:Landroid/content/Context;
    invoke-static {v2, p0}, Lcom/carmore/app/Scan140;->begin(Landroid/content/Context;Ljava/lang/Object;)V
    iget-object v2, p0, Lcom/carmore/shaded/mm2;->R5:Lcom/carmore/shaded/jg0;"""))
    anchor='    iput-boolean v0, p0, Lcom/carmore/shaded/mm2;->Y5:Z'
    s=method(s,' close()V',lambda b:replace(b,anchor,anchor+'\n    invoke-static {p0}, Lcom/carmore/app/Scan140;->end(Ljava/lang/Object;)V'))
    return s+"""
.method public static order140(Lcom/carmore/shaded/ug0;Ljava/util/List;Z)Ljava/util/List;
    .locals 2
    instance-of v0, p0, Lcom/carmore/shaded/em2;
    if-eqz v0, :return140
    check-cast p0, Lcom/carmore/shaded/em2;
    iget-object v0, p0, Lcom/carmore/shaded/em2;->H5:Lcom/carmore/shaded/mm2;
    iget-object v1, v0, Lcom/carmore/shaded/mm2;->J5:Landroid/content/Context;
    invoke-static {v1, v0, p1, p2}, Lcom/carmore/app/Channel140;->plan(Landroid/content/Context;Ljava/lang/Object;Ljava/util/List;Z)Ljava/util/List;
    move-result-object p1
    :return140
    return-object p1
.end method
"""

def settings(s):
    assert sha(s.encode())=='ade832e7fa22d41920bbce4cc5102cdffff1b1bfb530972e26ac984cbe3d6994'
    start=s.index('.method private final p137AddFallback(')
    card=s[start:s.index('.end method',start)].replace('p137AddFallback','p140AddChannel').replace('UsbFallback137','Channel140')
    card=replace(card,'    .registers 6',"""    .registers 6
    invoke-static {}, Lcom/carmore/app/Channel140;->available()Z
    move-result v0
    if-nez v0, :show140
    return-void
    :show140""")
    anchor='    invoke-direct {v1, v2}, Lcom/carmore/app/WirelessSettingsActivity;->p137AddFallback(Landroid/widget/LinearLayout;)V'
    return replace(s,anchor,anchor+'\n'+anchor.replace('p137AddFallback','p140AddChannel'))+'\n'+card+'.end method\n'

PATCHES={CONTROL:startup,MANAGER:manager,SETTINGS:settings}
