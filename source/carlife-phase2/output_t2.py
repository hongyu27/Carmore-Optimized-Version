"""Development only. Observe decoder format changes without changing buffer handling."""
from render import ACTIVITY, CODEC, SURFACE, FRAME, TARGET, once
from screen_projection import PICTURE
from wireless import edit

OUT = 'Lcom/carmore/carlife/DecodedOutput;'
ACT = 'L' + ACTIVITY + ';'
VIEW = 'Landroid/view/View;'


def decoder(s):
    field = 'Lb70;->cmOutput:' + OUT
    s = once(s, '# instance fields', '# instance fields\n.field private volatile cmOutput:' + OUT)
    start = f'    invoke-static {{p0, p3, v0}}, {FRAME}->start({TARGET}{CODEC}{SURFACE})V'
    s = once(s, start, start + f'''
    invoke-direct {{p0, p3, v0}}, Lb70;->cmBindOutput({CODEC}{SURFACE})V''')
    stop = f'    invoke-static {{p0}}, {FRAME}->stop({TARGET})V'
    # Do not detach the observer of a replacement codec after A() returns.
    clear = f'    iput-object v1, p0, Lb70;->b:{CODEC}'
    s = edit(s, '.method public final B()V', lambda m: once(m, clear, clear + f'\n    iput-object v1, p0, {field}'))
    s = edit(s, '.method public final e()V', lambda m: once(m, stop, stop + f'''
    const/4 v0, 0x0
    iput-object v0, p0, {field}'''))

    # The normal drain loop and its zero-timeout continuation share :goto_0.
    # Positive output indices keep the original branch and release sequence.
    def drain(m):
        m = once(m, '    if-ltz p2, :cond_90', '    if-ltz p2, :cm_negative')
        return m + f'''
    :cm_negative
    const/4 v0, -0x2
    if-ne p2, v0, :cond_90
    iget-object v0, p0, {field}
    if-eqz v0, :cond_90
    invoke-virtual {{v0, p1}}, {OUT}->changed({CODEC})V
    return-void
'''
    s = edit(s, '.method public final o('+CODEC+'I)V', drain)

    # Alternate drain on input starvation. Save the actual dequeuing codec in
    # v9 (dead around both calls); never look up a replacement after dequeue.
    def alternate(m):
        call = '    invoke-virtual {v0, v5, v6, v7}, ' + CODEC + '->dequeueOutputBuffer('
        if m.count(call) != 2:
            raise ValueError('unexpected alternate dequeue count')
        m = m.replace(call, '    move-object v9, v0\n' + call)
        return once(m, '    if-ltz v0, :cond_1d0', f'''    if-gez v0, :cm_has_output
    const/4 v5, -0x2
    if-ne v0, v5, :cond_1d0
    iget-object v5, p0, {field}
    if-eqz v5, :cond_1d0
    invoke-virtual {{v5, v9}}, {OUT}->changed({CODEC})V
    goto/16 :cond_1d0
    :cm_has_output''')
    s = edit(s, '.method public final l(I[B)V', alternate)
    return s + f'''
.method private cmBindOutput({CODEC}{SURFACE})V
    .locals 2
    const/4 v0, 0x0
    iput-object v0, p0, {field}
    if-eqz p2, :done
    sget-object v0, {ACT}->P1:{ACT}
    if-eqz v0, :done
    iget-object v0, v0, {ACT}->cmPicture:{PICTURE}
    if-eqz v0, :done
    new-instance v1, {OUT}
    invoke-direct {{v1, v0, p1, p2}}, {OUT}-><init>({PICTURE}{CODEC}{SURFACE})V
    iput-object v1, p0, {field}
    :done
    return-void
.end method
'''


def activity(s):
    pause = '    invoke-static {}, ' + FRAME + '->pause()V'
    s = once(s, pause, pause + f'''
    iget-object v0, p0, {ACT}->cmPicture:{PICTURE}
    invoke-virtual {{v0}}, {PICTURE}->surfaceLost()V
    const/4 v0, 0x0''')
    # On the main thread, check the exact renderer, surface and live connection.
    # FirstFrame's I flag is intentionally not used; midstream changes are valid.
    return s + f'''
.method public final cmCurrent({CODEC}{SURFACE}{VIEW})Z
    .locals 2
    sget-object v0, {ACT}->P1:{ACT}
    if-ne v0, p0, :no
    iget-boolean v0, p0, {ACT}->j1:Z
    if-nez v0, :no
    invoke-virtual {{p0}}, Landroid/app/Activity;->isFinishing()Z
    move-result v0
    if-nez v0, :no
    invoke-virtual {{p0}}, Landroid/app/Activity;->isDestroyed()Z
    move-result v0
    if-nez v0, :no
    iget-object v0, p0, {ACT}->e1:{VIEW}
    if-ne p3, v0, :no
    if-eqz p2, :no
    iget-object v0, p0, {ACT}->g1:{SURFACE}
    if-ne p2, v0, :no
    invoke-virtual {{p2}}, {SURFACE}->isValid()Z
    move-result v0
    if-eqz v0, :no
    sget-object v0, Lr00;->k:Lr00;
    if-eqz v0, :no
    iget-boolean v1, v0, Lr00;->i:Z
    if-eqz v1, :no
    sget-object v0, Lb70;->X:Lb70;
    if-eqz v0, :no
    iget-boolean v1, v0, Lb70;->J:Z
    if-nez v1, :no
    iget-object v1, v0, Lb70;->c:{SURFACE}
    if-ne v1, p2, :no
    iget-object v1, v0, Lb70;->b:{CODEC}
    if-ne v1, p1, :no
    const/4 v0, 0x1
    return v0
    :no
    const/4 v0, 0x0
    return v0
.end method
'''


def patch(root):
    edits = {'b70.smali': decoder, ACTIVITY + '.smali': activity}
    for name, update in edits.items():
        p = root / name
        p.write_text(update(p.read_text()))
    return set(edits)
