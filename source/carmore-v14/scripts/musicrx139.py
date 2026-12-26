"""Observe two pre-existing P2P audio aggregates on the pinned 138 listener."""
from hashlib import sha256

SOURCE = '44407c5172ee887e9e61d3ff7a87feae1436d8d44283c50a842f3f679a5f4554'
PP = 'Lcom/carmore/shaded/pp;'
OBSERVER = """
.method private final musicRx139(Ljava/lang/String;)V
    .locals 3
    :try_start_139
    if-eqz p1, :done_139
    iget-object v0, p0, Lcom/carmore/shaded/pp;->H5:Lcom/carmore/shaded/gq;
    invoke-virtual {v0}, Lcom/carmore/shaded/gq;->C()Lcom/carmore/shaded/mq;
    move-result-object v1
    sget-object v2, Lcom/carmore/shaded/mq;->I5:Lcom/carmore/shaded/mq;
    if-ne v1, v2, :done_139
    invoke-virtual {v0}, Lcom/carmore/shaded/gq;->G()Lcom/carmore/shaded/ln2;
    move-result-object v1
    sget-object v2, Lcom/carmore/shaded/ln2;->H5:Lcom/carmore/shaded/ln2;
    if-ne v1, v2, :done_139
    const-string v0, "Receive: audio type=102 "
    invoke-virtual {p1, v0}, Ljava/lang/String;->startsWith(Ljava/lang/String;)Z
    move-result v1
    if-nez v1, :emit_139
    const-string v0, "Audio UDP receive buffer type=102 "
    invoke-virtual {p1, v0}, Ljava/lang/String;->startsWith(Ljava/lang/String;)Z
    move-result v1
    if-eqz v1, :done_139
    :emit_139
    iget-object v0, p0, Lcom/carmore/shaded/pp;->S5:Landroid/content/Context;
    invoke-static {v0, p1}, Lcom/carmore/app/MusicRx139;->observe(Landroid/content/Context;Ljava/lang/String;)V
    :try_end_139
    .catchall {:try_start_139 .. :try_end_139} :drop_139
    :done_139
    return-void
    :drop_139
    move-exception v0
    return-void
.end method
"""

def controller(s):
    if sha256(s.encode()).hexdigest() != SOURCE:
        raise ValueError('MusicRx139 requires original 138 pp.smali')
    start = s.index('.method public static final synthetic X1(' + PP + 'Ljava/lang/String;)V')
    end = s.index('.end method', start)
    anchor = '    invoke-direct {p0, p1}, ' + PP + '->air135Tcp(Ljava/lang/String;)V'
    if s.count(anchor, start, end) != 1:
        raise ValueError('Missing active listener callback')
    i = s.index(anchor, start, end) + len(anchor)
    return s[:i] + '\n    invoke-direct {p0, p1}, ' + PP + '->musicRx139(Ljava/lang/String;)V' + s[i:] + OBSERVER
