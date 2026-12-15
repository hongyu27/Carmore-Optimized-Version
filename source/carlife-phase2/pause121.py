"""Keep manual USB exit and original automatic recovery on distinct paths."""
from pathlib import Path
from usb118 import ACT, GATE, REC, USB, once

EXIT = 'Lcom/carmore/carlife/UsbExit;'
CTX = 'Landroid/content/Context;'
DEVICE = 'Landroid/hardware/usb/UsbDevice;'


def activity(s):
    # Also restore on savedInstanceState, before Android can restore the fragments.
    fresh = '    invoke-static {p0}, '+EXIT+'->fresh(Landroid/app/Activity;)V'
    s = once(s, '    if-nez p1, :cm_recreated\n'+fresh+'\n    :cm_recreated', '')
    anchor = '    invoke-super {p0, p1}, Lcom/baidu/carlifevehicle/BaseActivity;->onCreate(Landroid/os/Bundle;)V'
    return once(s, anchor, fresh+'\n'+anchor)


def recovery(s):
    # Save before cancel(), even when the worker never gets to reconfigure the
    # accessory. cmEnd(true) and Wi-Fi are deliberately not USB user stops.
    anchor = '    invoke-static {v1}, '+GATE+'->stop(I)V'
    s = once(s, anchor, anchor+"""
    if-nez p0, :cm_not_exit
    const/4 v2, 0x2
    if-ne v1, v2, :cm_not_exit
    sget-object v2, @act->P1:@act
    invoke-static {}, Lo;->j()Lo;
    move-result-object v3
    iget-object v3, v3, Lo;->d:@device
    invoke-static {v2, v3}, @exit->pause(@ctx@device)V
    :cm_not_exit""")
    anchor = '    invoke-static {}, '+GATE+'->user()V'
    s = once(s, anchor, '    invoke-static {}, LCarMoreProjectionRecovery;->cmChoose()V')
    return s+"""
.method public static cmChoose()V
    .locals 1
    invoke-static {}, @gate->userStopped()Z
    move-result v0
    if-eqz v0, :release
    const-string v0, "USB manual stop cleared by explicit selection"
    invoke-static {v0}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    :release
    sget-object v0, @act->P1:@act
    invoke-static {v0}, @exit->choose(@ctx)V
    return-void
.end method
"""


def startup(s):
    old = """    if-eqz p2, :cm_normal
    sget-object v2, @act->P1:@act
    if-nez v2, :cm_normal
    invoke-static {p0}, @exit->blockReceiver(@ctx)Z
    move-result v2
    if-eqz v2, :cm_normal
    const-string v2, "USB auto-launch ignored after exit"
    invoke-static {v2}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    return-void
    :cm_normal"""
    s=once(s, expand(old), '')
    # Check both broadcast paths and direct activity delivery before signaling
    # the scanner. The original priority and ignore filters have already run.
    anchor = '    :cond_b3\n    invoke-static {}, LCarMoreAoaStartup;->signalChange()V'
    s=once(s,anchor,"""    :cond_b3
    invoke-static {p0, v1}, LCarMoreAoaStartup;->cmAllowUsbEvent(@ctx@device)Z
    move-result v2
    if-nez v2, :cm_new_wire
    return-void
    :cm_new_wire
    invoke-static {}, LCarMoreAoaStartup;->signalChange()V""")
    anchor = '    :cond_13\n    invoke-static {p0}, LCarMoreAoaStartup;->cmAttach('+DEVICE+')V'
    s=once(s,anchor,"""    :cond_13
    sget-object v0, @act->P1:@act
    invoke-static {v0, p0}, LCarMoreAoaStartup;->cmAllowUsbEvent(@ctx@device)Z
    move-result v0
    if-nez v0, :cm_activity_wire
    return-void
    :cm_activity_wire
    invoke-static {p0}, LCarMoreAoaStartup;->cmAttach(@device)V""")
    anchor = '    :try_start_42\n    invoke-virtual {v1}, '+DEVICE+'->getDeviceName()Ljava/lang/String;'
    s=once(s,anchor,"""    :try_start_42
    invoke-static {p0, v1}, @exit->removed(@ctx@device)V
    invoke-virtual {v1}, @device->getDeviceName()Ljava/lang/String;""")
    return s+"""
.method private static cmAllowUsbEvent(@ctx@device)Z
    .locals 3
    invoke-static {p1}, LCarMoreAoaStartup;->priority(@device)I
    move-result v0
    invoke-static {p0, p1, v0}, @exit->attach(@ctx@deviceI)I
    move-result v0
    if-nez v0, :eligible
    const-string v0, "USB attach ignored after manual stop"
    invoke-static {v0}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    const/4 v0, 0x0
    return v0
    :eligible
    const/4 v1, 0x2
    if-ne v0, v1, :original
    const-string v0, "USB new attachment after manual stop"
    invoke-static {v0}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    sget-object v0, @act->P1:@act
    if-eqz v0, :original
    sget v0, Lv00;->p:I
    if-ne v0, v1, :original
    invoke-static {}, Lr00;->a()Lr00;
    move-result-object v0
    iget-boolean v2, v0, Lr00;->h:Z
    if-nez v2, :original
    iget-boolean v2, v0, Lr00;->i:Z
    if-nez v2, :original
    # A live page can still have Recovery.stopped after a genuine new cable.
    # Use the normal mode switch once, including its cleanup deferral.
    invoke-static {}, Lv00;->a()Lv00;
    move-result-object v0
    const/4 v1, 0x0
    invoke-virtual {v0, v1}, Lv00;->k(I)V
    return v1
    :original
    const/4 v0, 0x1
    return v0
.end method
"""


def page(s):
    # g32 also calls J(false) to display settings. Only actual button dispatch
    # may release a stop. Keep the existing cards, mode persistence and colors.
    start=s.index('.method public final onClick(Landroid/view/View;)V')
    end=s.index('.end method',start)
    click=s[start:end]
    calls=[line for line in click.splitlines() if 'Lac1;->J(IZ)V' in line]
    if len(calls)!=4:
        raise ValueError('Unexpected CarLife button dispatch')
    click=click.replace('    invoke-virtual {p0, v0, v1}, Lac1;->J(IZ)V',
                        '    invoke-static {}, LCarMoreProjectionRecovery;->cmChoose()V\n'
                        '    invoke-virtual {p0, v0, v1}, Lac1;->J(IZ)V')
    for arg in ('v1','p1'):
        anchor='    invoke-virtual {p0, '+arg+', v1}, Lac1;->J(IZ)V'
        click=click.replace(anchor,'    invoke-static {}, LCarMoreProjectionRecovery;->cmChoose()V\n'+anchor)
    s=s[:start]+click+s[end:]
    anchor='    invoke-static {}, '+GATE+'->user()V\n    invoke-virtual {p2, p1}, Lv00;->k(I)V'
    s=once(s,anchor,"""    invoke-static {}, @gate->held()Z
    move-result v6
    if-nez v6, :goto_161
    invoke-virtual {p2, p1}, Lv00;->k(I)V""")
    for reg in ['v3','v1']:
        anchor='    const-string '+reg+', "没连上？点「有线重连」"'
        label=':cm_hint_'+reg
        s=once(s,anchor, f"""    invoke-static {{}}, @gate->userStopped()Z
    move-result {reg}
    if-eqz {reg}, {label}
    const-string {reg}, "已断开，点「有线重连」继续"
    goto {label}_ready
    {label}
{anchor}
    {label}_ready""")
    anchor='    const v8, 0x7f1204cb'
    s=once(s,anchor,"""    invoke-static {}, @gate->userStopped()Z
    move-result v8
    if-eqz v8, :cm_plug
    const-string v8, "等待手动连接"
    invoke-virtual {v5, v8}, Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V
    const-string v8, "USB auto-connect paused on connection page"
    invoke-static {v8}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    goto :cm_title_done
    :cm_plug
"""+anchor)
    anchor='    :goto_ec\n    invoke-virtual {v5, v8}, Landroid/widget/TextView;->setText(I)V'
    return once(s,anchor,anchor+'\n    :cm_title_done')


def expand(s):
    return (s.replace('@act','L'+ACT+';').replace('@device',DEVICE).replace('@ctx',CTX)
            .replace('@exit',EXIT).replace('@gate',GATE))


def patch(root:Path)->set:
    edits={ACT:activity,REC:recovery,USB:startup,'ac1':page}
    for name,edit in edits.items():
        path=root/(name+'.smali')
        path.write_text(expand(edit(path.read_text())))
    return {name+'.smali' for name in edits}
