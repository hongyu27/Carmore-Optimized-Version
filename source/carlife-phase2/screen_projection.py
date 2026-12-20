"""U004-4/5 and C5, only after the pinned 123 and U006 patches."""
from pathlib import Path

from usb118 import ACT, once
from wireless import edit

PICTURE = 'Lcom/carmore/carlife/PictureLayout;'
GESTURE = 'Lcom/carmore/carlife/PictureGesture;'


def code(text):
    return (text.replace('@act', 'L' + ACT + ';').replace('@picture', PICTURE)
            .replace('@target', PICTURE[:-1] + '$Target;').replace('@gesture', GESTURE)
            .replace('@event', 'Landroid/view/MotionEvent;'))


def request(m):
    # Resolve the pair once. Preserve the active request on an actual renderer
    # rebind. Only the original negotiation paths can start a new request.
    call = code('    invoke-virtual {p0}, @act->m()[I')
    end = code('    iput v0, p0, @act->I1:I')
    if m.count(call) != 2 or m.count(end) != 1:
        raise ValueError('Video request flow changed')
    m = m[:m.index(call)] + code("""    const-string v3, "surface-rebind"
    invoke-virtual {v3, p1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
    move-result v3
    if-eqz v3, :cm_choose
    iget-object v3, p0, @act->cmPicture:@picture
    invoke-virtual {v3}, @picture->lastRequest()[I
    move-result-object v0
    if-nez v0, :cm_pair
    :cm_choose
    invoke-virtual {p0}, @act->m()[I
    move-result-object v0
    :cm_pair
    const/4 v1, 0x0
    const/4 v2, 0x1
    aget v3, v0, v1
    iput v3, p0, @act->H1:I
    aget v0, v0, v2
""") + m[m.index(end):]
    anchor = '    const v10, 0x18007'
    return once(m, anchor, code("""    iget-object v10, p0, @act->cmPicture:@picture
    invoke-virtual {v10, v8, v7}, @picture->request(II)V
""") + anchor)


def resolution(s):
    # Use the same default for the menu and the encoder. Saved selections,
    # including automatic, bypass this branch entirely. Never write preferences.
    anchor = '    const/4 v0, 0x3'
    return edit(s, '.method public static l()I', lambda m: once(m, anchor, code("""    sget-object v0, @act->P1:@act
    if-eqz v0, :cm_no_window
    iget-object v0, v0, @act->a1:Landroid/view/ViewGroup;
    invoke-static {v0}, @picture->lowMemoryDefault(Landroid/view/ViewGroup;)I
    move-result v0
    return v0
    :cm_no_window
""") + anchor))


def activity(s):
    s = once(s, '# interfaces', code('# interfaces\n.implements @target'))
    s = once(s, '# instance fields', code('# instance fields\n.field public final cmPicture:@picture'))
    base = '    invoke-direct {p0}, Lcom/baidu/carlifevehicle/BaseActivity;-><init>()V'
    s = once(s, base, base + code("""
    new-instance v0, @picture
    invoke-direct {v0, p0}, @picture-><init>(@target)V
    iput-object v0, p0, @act->cmPicture:@picture"""))
    detach = code('    invoke-static {p0}, Lqb2;->cmDetach(@act)V')
    s = once(s, detach, code("""    iget-object v0, p0, @act->cmPicture:@picture
    invoke-virtual {v0}, @picture->detach()V
""") + detach)
    s = once(s, '.method public final m()[I', '.method public final cmOriginalSize()[I')
    s = edit(s, '.method public final K(Ljava/lang/String;)V', request)
    invalid = '.method public final q()[I\n    .registers 6'
    s = once(s, invalid, invalid + code("""
    iget-object v0, p0, @act->cmPicture:@picture
    invoke-virtual {v0}, @picture->lastRequest()[I
    move-result-object v0
    if-eqz v0, :cm_original_fallback
    return-object v0
    :cm_original_fallback"""))
    anchor = '    :try_start_6\n'
    s = edit(s, '.method public final k(Ljava/lang/String;)V', lambda m: once(m, anchor, anchor + code("""    iget-object v3, p0, @act->cmPicture:@picture
    iget-object v4, p0, @act->a1:Landroid/view/ViewGroup;
    iget-object v5, p0, @act->e1:Landroid/view/View;
    iget v6, p0, @act->J1:I
    iget v7, p0, @act->K1:I
    invoke-virtual {v3, v4, v5, v6, v7}, @picture->fit(Landroid/view/ViewGroup;Landroid/view/View;II)Z
    move-result v3
    if-eqz v3, :cm_original_fit
    return-void
    :cm_original_fit
""")))
    for state, registers in (('Created',4),('Destroyed',3)):
        header = ('.method public final surface' + state + '(Landroid/view/SurfaceHolder;)V\n'
                  '    .registers ' + str(registers))
        s = once(s, header, header + code("""
    iget-object v0, p0, @act->cmPicture:@picture
    invoke-virtual {v0}, @picture->surfaceLost()V"""))
    header = '.method public final surfaceChanged(Landroid/view/SurfaceHolder;III)V\n    .registers 5'
    s = once(s, header, header + code("""
    invoke-interface {p1}, Landroid/view/SurfaceHolder;->getSurface()Landroid/view/Surface;
    move-result-object p2
    invoke-direct {p0, p2, p3, p4}, @act->cmSameSurface(Landroid/view/Surface;II)Z
    move-result p2
    if-eqz p2, :cm_original_surface
    return-void
    :cm_original_surface"""))
    return s + code("""

.method public final m()[I
    .locals 3
    invoke-static {}, Lxh2;->k()Z
    move-result v0
    if-nez v0, :cm_auto
    invoke-static {}, Lxh2;->i()I
    move-result v0
    if-lez v0, :cm_auto
    const/16 v1, 0xd
    if-gt v0, v1, :cm_auto
    invoke-static {v0}, Lxh2;->o(I)[I
    move-result-object v0
    return-object v0
    :cm_auto
    iget-object v0, p0, @act->a1:Landroid/view/ViewGroup;
    invoke-static {}, Lj31;->S()I
    move-result v1
    sget-object v2, Li31;->I0:[[I
    invoke-static {v0, v1, v2}, @picture->choose(Landroid/view/ViewGroup;I[[I)[I
    move-result-object v0
    if-nez v0, :cm_chosen
    invoke-virtual {p0}, @act->cmOriginalSize()[I
    move-result-object v0
    :cm_chosen
    return-object v0
.end method

.method public final cmBounds(IIIIII)V
    .locals 2
    sget-object v0, @act->P1:@act
    if-ne v0, p0, :done
    invoke-static {}, Lqb2;->c()Lqb2;
    move-result-object v0
    invoke-virtual {v0}, Lqb2;->cmResizeTouch()V
    iput p1, v0, Lqb2;->E0:I
    iput p2, v0, Lqb2;->F0:I
    invoke-virtual {v0, p3, p4, p5, p6}, Lqb2;->j(IIII)V
    :done
    return-void
.end method

.method public final cmPictureEvent(Ljava/lang/String;)V
    .locals 0
    invoke-static {p1}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    return-void
.end method

.method private cmSameSurface(Landroid/view/Surface;II)Z
    .locals 2
    iget-object v0, p0, @act->cmPicture:@picture
    invoke-virtual {v0, p2, p3}, @picture->consumeResize(II)Z
    move-result v0
    if-eqz v0, :normal
    iget-boolean v0, p0, @act->i1:Z
    if-nez v0, :normal
    iget-boolean v0, p0, @act->j1:Z
    if-nez v0, :normal
    if-eqz p1, :normal
    invoke-virtual {p1}, Landroid/view/Surface;->isValid()Z
    move-result v0
    if-eqz v0, :normal
    iget-object v0, p0, @act->h1:Landroid/view/View;
    iget-object v1, p0, @act->e1:Landroid/view/View;
    if-ne v0, v1, :normal
    iget-object v0, p0, @act->g1:Landroid/view/Surface;
    if-ne v0, p1, :normal
    invoke-static {}, Lb70;->h()Lb70;
    move-result-object v0
    iget-object v1, v0, Lb70;->c:Landroid/view/Surface;
    if-ne v1, p1, :normal
    iget-object v1, v0, Lb70;->b:Landroid/media/MediaCodec;
    if-eqz v1, :normal
    const/4 v0, 0x1
    return v0
    :normal
    const/4 v0, 0x0
    return v0
.end method
""")


def reply(s):
    # v7 is free only after U006 has consumed the socket's attempt token.
    token = '    :try_end_369\n'
    return once(s, token, code("""    iget-object v7, v1, Lmv;->b:@act
    iget-object v7, v7, @act->cmPicture:@picture
    invoke-virtual {v7, v5, v0, v6}, @picture->reply(IIZ)V
""") + token)


def touch_manager(s):
    guard = '.field private final cmGuard:Lcom/carmore/carlife/TouchGuard;'
    s = once(s, guard, guard + code('\n.field public final cmGesture:@gesture'))
    init = '    iput-object v0, p0, Lqb2;->cmGuard:Lcom/carmore/carlife/TouchGuard;'
    s = once(s, init, init + code("""
    new-instance v0, @gesture
    invoke-direct {v0}, @gesture-><init>()V
    iput-object v0, p0, Lqb2;->cmGesture:@gesture"""))
    reset = '.method private cmReset(Lwk2;)V\n    .locals 3'
    s = once(s, reset, reset + code("""
    iget-object v0, p0, Lqb2;->cmGesture:@gesture
    invoke-virtual {v0}, @gesture->clear()V"""))
    anchor = '    if-eqz p2, :legacy'
    s = edit(s, '.method public final cmRoute(', lambda m: once(m, anchor, code("""    iget-object v1, p0, Lqb2;->cmGesture:@gesture
    invoke-virtual {v1, v0, p2}, @gesture->accept(@eventZ)V
""") + anchor))
    # Modern projection sends CANCEL through the existing ordered touch queue.
    # Legacy gestures keep the original detector's up/timer path; no synchronous
    # socket writes or invented clicks from a layout callback.
    return s + code("""
.method public final cmResizeTouch()V
    .locals 4
    iget-object v0, p0, Lqb2;->cmGesture:@gesture
    invoke-virtual {v0}, @gesture->cancel()@event
    move-result-object v1
    if-eqz v1, :done
    iget-object v2, p0, Lqb2;->cmSocket:Lwk2;
    invoke-static {}, Lv00;->a()Lv00;
    move-result-object v3
    iget-object v3, v3, Lv00;->k:Lwk2;
    if-ne v2, v3, :recycle
    invoke-virtual {v0}, @gesture->modern()Z
    move-result v0
    if-eqz v0, :recycle
    if-eqz v2, :reset
    invoke-virtual {p0, v1}, Lqb2;->f(@event)V
    :reset
    iget-object v2, p0, Lqb2;->cmGuard:Lcom/carmore/carlife/TouchGuard;
    const/4 v3, 0x0
    invoke-virtual {v2, v3}, Lcom/carmore/carlife/TouchGuard;->reset(Landroid/view/GestureDetector;)V
    :recycle
    invoke-virtual {v1}, @event->recycle()V
    :done
    return-void
.end method
""")


def overlay(s):
    s = once(s, '    .locals 2', '    .locals 4')
    return once(s, code("""    const/4 p1, 0x0
    invoke-virtual {v0, p2, v1, p1}, Lqb2;->cmRoute(@eventZLandroid/view/View;)V"""), code("""    iget-object v2, v0, Lqb2;->N0:@act
    if-eqz v2, :cm_no_parent
    iget-object v2, v2, @act->a1:Landroid/view/ViewGroup;
    goto :cm_map
    :cm_no_parent
    const/4 v2, 0x0
    :cm_map
    iget-object v3, v0, Lqb2;->cmGesture:@gesture
    invoke-virtual {v3, p2, p1, v2}, @gesture->local(@eventLandroid/view/View;Landroid/view/View;)@event
    move-result-object v2
    const/4 p1, 0x0
    :cm_start
    invoke-virtual {v0, v2, v1, p1}, Lqb2;->cmRoute(@eventZLandroid/view/View;)V
    :cm_end
    .catchall {:cm_start .. :cm_end} :cm_failed
    if-eq v2, p2, :cm_done
    invoke-virtual {v2}, @event->recycle()V
    goto :cm_done
    :cm_failed
    move-exception v3
    if-eq v2, p2, :cm_throw
    invoke-virtual {v2}, @event->recycle()V
    :cm_throw
    throw v3
    :cm_done"""))


def patch(root: Path) -> set:
    edits = {ACT: activity, 'qb2': touch_manager, 'mb2': overlay, 'mv': reply, 'xh2': resolution}
    results = {name + '.smali': change((root / (name + '.smali')).read_text(encoding='utf-8'))
               for name, change in edits.items()}
    for name, text in results.items():
        (root / name).write_text(text, encoding='utf-8')
    return set(results)
