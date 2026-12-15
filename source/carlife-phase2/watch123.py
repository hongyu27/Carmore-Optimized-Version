"""E5. Sample existing objects off the UI thread and unbind a destroyed touch owner."""
from phone119 import once
from touch import ACTIVITY

HEALTH = 'Lcom/carmore/carlife/SessionHealth;'
ACT = 'L' + ACTIVITY + ';'
TRACK = 'Landroid/media/AudioTrack;'


def diagnostics(s):
    # The same store also occurs in the old 60 s checkpoint. Only tag connected().
    before, connected = s.split('.method public static connected()V')
    line = '    sput-wide v0, LCarMoreDiagnostics;->lastSummary:J'
    connected = once(connected, line, line + f"""
    sget v1, Lv00;->p:I
    invoke-static {{v1}}, {HEALTH}->open(I)V""")
    end = '    sput-wide v2, LCarMoreDiagnostics;->connectedAt:J'
    connected = once(connected, end, end + f"""
    invoke-static {{}}, {HEALTH}->closed()V""")
    anchor = '    :cond_d3\n    return-void\n.end method\n\n'
    before = once(before, anchor, """    :cond_d3
    invoke-static {}, LCarMoreDiagnostics;->cmSample()V
    return-void
.end method

""")
    sample = f"""
.method private static cmSample()V
    .locals 7
    :start
    invoke-static {{}}, {HEALTH}->due(){HEALTH}
    move-result-object v0
    if-eqz v0, :done
    const/4 v1, 0x0
    const/4 v2, 0x0
    const/4 v3, 0x0
    const/4 v4, 0x0
    const/4 v5, 0x0
"""
    for cls, field, slots in [('cd','C',[(1,'a'),(2,'b')]),
                              ('ed','L',[(3,'a'),(4,'b')]), ('fd','i',[(5,'a')])]:
        sample += f"""    sget-object v6, L{cls};->{field}:L{cls};
    if-eqz v6, :skip_{cls}
"""
        for reg, slot in slots:
            sample += f'    iget-object v{reg}, v6, L{cls};->{slot}:{TRACK}\n'
        sample += f'    :skip_{cls}\n'
    sample += f"""    invoke-virtual/range {{v0 .. v5}}, {HEALTH}->tracks({TRACK * 5})V
    sget-object v6, Lb70;->X:Lb70;
    if-eqz v6, :touch
    iget-object v1, v6, Lb70;->b:Landroid/media/MediaCodec;
    iget-object v2, v6, Lb70;->d:La70;
    iget-object v3, v6, Lb70;->e:Lk;
    invoke-virtual {{v0, v1, v2, v3}}, {HEALTH}->video(Ljava/lang/Object;Ljava/lang/Thread;Ljava/lang/Thread;)V
    :touch
    sget-object v6, Lqb2;->Q0:Lqb2;
    if-eqz v6, :channels
    iget-object v1, v6, Lqb2;->X:Ljava/lang/Thread;
    iget-object v2, v6, Lqb2;->N0:{ACT}
    invoke-virtual {{v0, v1, v2}}, {HEALTH}->touch(Ljava/lang/Thread;Ljava/lang/Object;)V
    :channels
    sget-object v6, Lv00;->o:Lv00;
    if-eqz v6, :finish
"""
    for letter in 'fghijk':
        sample += f"""    iget-object v1, v6, Lv00;->{letter}:Lwk2;
    invoke-virtual {{v0, v1}}, {HEALTH}->channel(Ljava/lang/Object;)V
"""
    sample += f"""    :finish
    invoke-virtual {{v0}}, {HEALTH}->finish()Ljava/lang/String;
    move-result-object v1
    if-eqz v1, :done
    invoke-static {{v1}}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    :end
    .catch Ljava/lang/RuntimeException; {{:start .. :end}} :unavailable
    :done
    return-void
    :unavailable
    move-exception v0
    return-void
.end method
"""
    return before + '.method public static connected()V' + connected + sample


def owner(s):
    # Do not clear these in l(): normal listener registration also calls it.
    return s + f"""
.method public static cmDetach({ACT})V
    .locals 2
    sget-object v0, Lqb2;->Q0:Lqb2;
    if-eqz v0, :done
    iget-object v1, v0, Lqb2;->N0:{ACT}
    if-ne v1, p0, :done
    invoke-virtual {{v0}}, Lqb2;->l()V
    iget-object v1, v0, Lqb2;->N0:{ACT}
    if-ne v1, p0, :done
    const/4 v1, 0x0
    iput-object v1, v0, Lqb2;->N0:{ACT}
    iput-object v1, v0, Lqb2;->M0:Landroid/view/GestureDetector;
    iput-object v1, v0, Lqb2;->O0:Lob2;
    iput-object v1, v0, Lqb2;->P0:Lob2;
    iput-object v1, v0, Lqb2;->cmLegacy:Lsr0;
    :done
    return-void
.end method
"""


def destroy(s):
    head = '.method public final onDestroy()V\n    .registers 9'
    return once(s, head, head + f'\n    invoke-static {{p0}}, Lqb2;->cmDetach({ACT})V')


def patch(root):
    updates = {'CarMoreDiagnostics.smali': diagnostics, 'qb2.smali': owner,
               ACTIVITY + '.smali': destroy}
    for name, rewrite in updates.items():
        path = root / name
        path.write_text(rewrite(path.read_text()))
    return set(updates)
