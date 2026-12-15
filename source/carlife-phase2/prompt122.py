"""Preserve the 116 dual-track gates and first write. One non-blocking tail at most."""
from pathlib import Path
from audio import _replace

T = 'Lcom/carmore/carlife/PromptAudio;'
TRACK = 'Landroid/media/AudioTrack;'


def method(text, signature, fn):
    pre, tail = text.split('.method public final '+signature+'\n')
    body, post = tail.split('.end method', 1)
    return pre+'.method public final '+signature+'\n'+fn(body)+'.end method'+post


def manager(s, cl, role):
    own='L'+cl+';'
    obj=own+'->cmPrompt:'+T
    kind=own+'->'+role+':I'
    s=_replace(s, '# instance fields', '# instance fields\n.field private cmPrompt:'+T)
    # The common exit is shared by both a newly created track and a reused one.
    def begin(g):
        return _replace(g, '    return-void', f"""    iget v0, p0, {kind}
    iget-object v1, p0, {own}->b:{TRACK}
    invoke-static {{v0, v1}}, {T}->begin(I{TRACK}){T}
    move-result-object v2
    iput-object v2, p0, {obj}
    if-eqz v0, :cm_nav
    const/4 v2, 0x1
    if-ne v0, v2, :cm_started
    const/4 v2, 0x5
    goto :cm_route
    :cm_nav
    const/4 v2, 0x4
    :cm_route
    invoke-static {{v1, v2}}, Lgn1;->cmTrack({TRACK}I)V
    :cm_started
    return-void""")

    def write(d):
        # A positive aligned short write passes through the complete original
        # PLAYING and focus checks again. VR follows the original single write.
        d=_replace(d,'    .registers 5',f"""    .registers 8
    const/4 v3, 0x0
    iget-object v2, p0, {obj}
    :cm_again""")
        d=_replace(d, '    if-eqz v1, :cond_22', f"""    if-nez v1, :cm_authorized
    if-eqz v2, :cond_22
    if-nez v3, :cond_22
    invoke-virtual {{v2}}, {T}->blocked()V
    goto :cond_22
    :cm_authorized""")
        original='    invoke-virtual {v0, p2, v1, p1}, '+TRACK+'->write([BII)I'
        return _replace(d,original,f"""    if-eqz v2, :cm_first
    iget v4, p0, {kind}
    if-nez v4, :cm_mismatch
    iget-object v4, p0, {obj}
    if-ne v2, v4, :cm_mismatch
    if-eqz v3, :cm_observe
    invoke-virtual {{v2, v0, p2, v3, p1}}, {T}->tail({TRACK}[BII)V
    goto :cm_done
    :cm_mismatch
    if-nez v3, :cm_done
    const/4 v2, 0x0
    goto :cm_first
    :cm_observe
    invoke-virtual {{v2, v0}}, {T}->before({TRACK})V
    :cm_first
{original}
    move-result v3
    if-eqz v2, :cm_done
    invoke-virtual {{v2, v0, p1, v3}}, {T}->wrote({TRACK}II)Z
    move-result v4
    if-eqz v4, :cm_done
    goto :cm_again
    :cm_done""")

    def finish(i):
        return _replace(i, '    .registers 3', f"""    .registers 3
    iget-object v0, p0, {obj}
    if-eqz v0, :cm_end
    const/4 v1, 0x0
    iput-object v1, p0, {obj}
    invoke-virtual {{v0}}, {T}->summary()Ljava/lang/String;
    move-result-object v0
    invoke-static {{v0}}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    :cm_end""")

    s=method(s,'g(IIII)V',begin)
    s=method(s,'d(I[B)V',write)
    return method(s,'i()V',finish)


def patch(root: Path) -> set:
    # audio.py has already pinned the original hashes for these two classes.
    edits={cl+'.smali':manager((root/(cl+'.smali')).read_text(),cl,role)
           for cl,role in [('cd','s'),('ed','A')]}
    for name,body in edits.items():
        (root/name).write_text(body)
    return set(edits)
