"""Keep the pinned CarLife dock usable after explicit wired and wireless stops."""
from pathlib import Path

from usb118 import REC, once

PROMPT = 'Lcom/carmore/carlife/WirelessPrompt;'
EXIT = 'Lcom/carmore/carlife/WirelessExit;'


def page(s):
    # Remember what this view actually drew. K() can migrate preferences and
    # M() alone can still reflect the old transport during a mode change.
    s = once(s, '# instance fields', """# instance fields
.field public volatile cmWiredSelected:Z
.field private cmShowsWiredStop:Z""")
    s = once(s, '.field public y1:Lzb1;', '.field public volatile y1:Lzb1;')
    anchor = '    invoke-static {p1}, Lac1;->O(I)V'
    s = once(s, anchor, anchor + """
    iput-boolean v3, p0, Lac1;->cmWiredSelected:Z
    iput-boolean v0, p0, Lac1;->cmShowsWiredStop:Z""")
    # J draws the selected mode on creation, return from settings and explicit
    # selection. Drawing a paused page may only start the passive listener.
    anchor = '    :cond_115\n    if-eqz p2, :cond_15a'
    s = once(s, anchor, """    :cond_115
    iget-object v5, p0, Llg;->o1:Landroid/view/View;
    invoke-static {v5, p1}, @prompt->bind(Landroid/view/View;I)Z
    move-result v5
    if-eqz v5, :cm_normal_page
    invoke-virtual {p0}, Lac1;->R()V
    invoke-static {}, LCarMoreProjectionRecovery;->cmListenWireless()V
    return-void
    :cm_normal_page
    invoke-virtual {p0}, Lac1;->cmWiredWaiting()Z
    move-result v5
    if-eqz v5, :cm_restore_page
    return-void
    :cm_restore_page
    if-eqz p2, :cond_15a""")

    # A late status from the old AOA session may update a cached fragment.
    anchor = '.method public final S(Ljava/lang/String;)V\n    .registers 5'
    s = once(s, anchor, anchor + """
    invoke-virtual {p0}, Lac1;->cmWiredWaiting()Z
    move-result v0
    if-eqz v0, :cm_normal_status
    return-void
    :cm_normal_status""")

    # Never release a manual stop from the automatic retry callback N().
    anchor = '.method public final N()V\n    .registers 4'
    s = once(s, anchor, anchor + """
    invoke-virtual {p0}, Lac1;->cmWiredWaiting()Z
    move-result v0
    if-eqz v0, :cm_check_wireless
    return-void
    :cm_check_wireless
    invoke-virtual {p0}, Lac1;->cmWirelessWaiting()Z
    move-result v0
    if-eqz v0, :cm_normal_auto
    return-void
    :cm_normal_auto""")

    # Explicit retry button. Preserve wired and fallback modes, and let the
    # wireless owner reject stale confirmation IDs before cmChoose or J.
    anchor = '    if-eqz v0, :cm_retry_wired'
    s = once(s, anchor, anchor + """
    const/4 v1, 0x1
    if-ne v0, v1, :cm_other_retry
    invoke-static {}, LCarMoreProjectionRecovery;->cmRetryWireless()Z
    move-result v0
    if-eqz v0, :cm_select_retry
    return-void
    :cm_other_retry""")
    anchor = '    if-eqz v0, :cm_regular_retry'
    s = once(s, anchor, anchor + '\n    :cm_select_retry')

    # The existing dock card is also the confirmation control. No other view
    # dispatch or programmatic mode restoration reaches cmRetryWireless().
    anchor = '    if-ne p1, v0, :cond_37\n\n    .line 50'
    s = once(s, anchor, """    if-ne p1, v0, :cond_37
    invoke-static {}, LCarMoreProjectionRecovery;->cmRetryWireless()Z
    move-result v0
    if-eqz v0, :cm_select_wireless
    return-void
    :cm_select_wireless

    .line 50""")
    anchor = '    invoke-super {p0}, Llg;->q()V'
    s = once(s, anchor, """    iget-object v0, p0, Llg;->o1:Landroid/view/View;
    invoke-static {v0}, @prompt->unbind(Landroid/view/View;)V
    const/4 v0, 0x0
    iput-boolean v0, p0, Lac1;->cmWiredSelected:Z
    iput-boolean v0, p0, Lac1;->cmShowsWiredStop:Z
""" + anchor)

    # The fragment manager hides rather than destroys the connection page.
    # Redraw an existing view without re-entering J's mode/transport logic.
    s += """
# Handler delays exclude deep sleep. Recheck the actual elapsed-time deadline
# when resuming, even if the expiry callback has not run on this firmware.
.method public final v()V
    .locals 1
    invoke-super {p0}, Llg;->v()V
    invoke-virtual {p0}, Lac1;->cmWiredWaiting()Z
    move-result v0
    if-eqz v0, :cm_check_wireless
    return-void
    :cm_check_wireless
    iget-object v0, p0, Llg;->o1:Landroid/view/View;
    invoke-static {v0}, @prompt->refresh(Landroid/view/View;)Z
    return-void
.end method

# The existing P() restores the wired icon, panel and guidance and hides
# progress and retry. Only the dock's original click listener owns consent.
.method public final cmWiredWaiting()Z
    .locals 2
    iget-boolean v0, p0, Lac1;->cmWiredSelected:Z
    if-eqz v0, :original
    iget-object v0, p0, Llg;->o1:Landroid/view/View;
    if-eqz v0, :original
    iget-object v0, p0, Lac1;->H1:Landroid/widget/TextView;
    if-eqz v0, :original
    invoke-static {}, Lcom/carmore/carlife/UsbCycle;->userStopped()Z
    move-result v0
    if-eqz v0, :released
    iget-boolean v0, p0, Lac1;->cmShowsWiredStop:Z
    if-nez v0, :waiting
    invoke-virtual {p0}, Lac1;->R()V
    iget-object v0, p0, Lac1;->z1:Lbd;
    if-eqz v0, :draw
    const/16 v1, 0x3ea
    invoke-virtual {v0, v1}, Landroid/os/Handler;->removeMessages(I)V
    const/16 v1, 0x3eb
    invoke-virtual {v0, v1}, Landroid/os/Handler;->removeMessages(I)V
    const/16 v1, 0x3f3
    invoke-virtual {v0, v1}, Landroid/os/Handler;->removeMessages(I)V
    :draw
    invoke-virtual {p0}, Lac1;->P()V
    iget-object v0, p0, Lac1;->H1:Landroid/widget/TextView;
    const-string v1, "等待手动连接"
    invoke-virtual {v0, v1}, Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V
    :waiting
    const/4 v0, 0x1
    iput-boolean v0, p0, Lac1;->cmShowsWiredStop:Z
    return v0
    :released
    # A physical replug or an explicit retry with an old handle can start
    # without J(). Restore the two stale labels once, before the next event.
    iget-boolean v0, p0, Lac1;->cmShowsWiredStop:Z
    if-eqz v0, :original
    const/4 v0, 0x0
    iput-boolean v0, p0, Lac1;->cmShowsWiredStop:Z
    iget-object v0, p0, Lac1;->H1:Landroid/widget/TextView;
    const v1, 0x7f1204cb
    invoke-virtual {v0, v1}, Landroid/widget/TextView;->setText(I)V
    iget-object v0, p0, Lac1;->v1:Landroid/widget/TextView;
    if-eqz v0, :original
    const-string v1, "没连上？点「有线重连」"
    invoke-virtual {v0, v1}, Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V
    :original
    const/4 v0, 0x0
    return v0
.end method

.method public final cmWirelessWaiting()Z
    .locals 1
    invoke-static {}, @exit->held()Z
    move-result v0
    if-eqz v0, :original
    iget-object v0, p0, Llg;->o1:Landroid/view/View;
    invoke-static {v0}, @prompt->refresh(Landroid/view/View;)Z
    move-result v0
    if-eqz v0, :original
    invoke-virtual {p0}, Lac1;->R()V
    invoke-static {}, LCarMoreProjectionRecovery;->cmListenWireless()V
    const/4 v0, 0x1
    return v0
    :original
    const/4 v0, 0x0
    return v0
.end method
"""
    return s.replace('@prompt', PROMPT).replace('@exit', EXIT)


def disconnected(s):
    anchor = '    invoke-virtual {v3, v4}, Lr5;->K(Llg;)V'
    return once(s, anchor, anchor + """
    invoke-virtual {v4}, Lac1;->cmWiredWaiting()Z
    move-result v3
    if-nez v3, :cm_page_ready
    invoke-virtual {v4}, Lac1;->cmWirelessWaiting()Z
    :cm_page_ready""")


def messages(s):
    # bd is a shared handler. Only the ac1 case can render the legacy failure
    # screen (0x3ea) or restart the progress indicator and timer (0x3eb).
    anchor = '    :try_start_a9\n    invoke-static {}, Lac1;->M()Z'
    return once(s, anchor, """    :try_start_a9
    invoke-virtual {v4}, Lac1;->cmWiredWaiting()Z
    move-result v0
    if-eqz v0, :cm_check_wireless
    return-void
    :cm_check_wireless
    invoke-virtual {v4}, Lac1;->cmWirelessWaiting()Z
    move-result v0
    if-eqz v0, :cm_normal_message
    return-void
    :cm_normal_message
    invoke-static {}, Lac1;->M()Z""")


def timer(s):
    # Only the connection-page case. Do not touch the shared touch watchdog.
    # A cancelled task can still run after x1 has been replaced on a retry.
    anchor = '    iget-object v2, v0, Lac1;->x1:Ljava/util/Timer;'
    return once(s, anchor, """    iget-object v2, v0, Lac1;->y1:Lzb1;
    if-ne v2, p0, :cond_63
    iget-boolean v2, v0, Lac1;->cmWiredSelected:Z
    if-eqz v2, :cm_timer_active
    invoke-static {}, Lcom/carmore/carlife/UsbCycle;->userStopped()Z
    move-result v2
    if-nez v2, :cond_63
    :cm_timer_active
""" + anchor)


def patch(root: Path) -> set:
    changes = {'ac1': page, REC: disconnected, 'bd': messages, 'zb1': timer}
    for name, change in changes.items():
        path = root / (name + '.smali')
        path.write_text(change(path.read_text(encoding='utf-8')), encoding='utf-8')
    return {name + '.smali' for name in changes}
