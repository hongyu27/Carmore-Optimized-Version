"""V1.3 manual CarLife stops apply to either transport, including cold starts."""
from pathlib import Path

from usb118 import ACT, REC, once
from wireless import CTX, EXIT, WIRED_STATUS, edit

USB = 'Lcom/carmore/carlife/UsbExit;'
SERVICE = 'com/unifiedconnect/app/AndroidRuntimeService'
CONNECT = 'com/baidu/carlifevehicle/connect/ConnectService'
CHOOSE = f'    invoke-static {{}}, L{REC};->cmChoose()V'


def service(text):
    anchor = f'    invoke-static {{v0}}, {EXIT}->restore({CTX})V'
    return once(text, anchor, anchor + f'\n    invoke-static {{v0}}, {USB}->restore({CTX})V')


def connect(text):
    anchor = '    :cond_16\n    sget v0, Landroid/os/Build$VERSION;->SDK_INT:I'
    return edit(text, '.method public final onCreate()V', lambda m: once(m, anchor, f"""    :cond_16
    invoke-static {{p0}}, {USB}->restore({CTX})V
    sget v0, Landroid/os/Build$VERSION;->SDK_INT:I"""))


def activity(text):
    # Track where the dialog opened, not just which link happens to be live
    # when the driver confirms after a possible EOF.
    field = '.field public cmUsbDialog:Z'
    text = once(text, field, field + '\n.field public cmWifiDialog:Z')
    anchor = f'    iput-boolean v1, p0, L{ACT};->cmUsbDialog:Z'
    return once(text, anchor, anchor + f"""
    sget v1, Lv00;->p:I
    const/4 v2, 0x5
    if-ne v1, v2, :cm_idle_wifi
    invoke-static {{p0}}, L{REC};->cmHasProjection(L{ACT};)Z
    move-result v1
    goto :cm_save_wifi
    :cm_idle_wifi
    const/4 v1, 0x0
    :cm_save_wifi
    iput-boolean v1, p0, L{ACT};->cmWifiDialog:Z""")


def receiver(text):
    # The USB worker can finish all six sockets while MD_EXIT is in the UI queue.
    anchor = '    const/4 v1, 0x5\n    if-ne v0, v1, :cm_ready'
    return edit(text, '.method public final declared-synchronized projectionReady(',
                lambda m: once(m, anchor, f"""    const/4 v1, 0x2
    if-ne v0, v1, :cm_other_link
    invoke-static {{v0}}, L{REC};->cmBlocked(I)Z
    move-result v0
    if-nez v0, :cm_cancel_ready
    goto :cm_ready
    :cm_other_link
{anchor}"""))


def phone(text):
    # Keep the exact packet/attempt identity checks. Both USB and Wi-Fi need
    # the independent delivery when Activity destruction drains mv's queue.
    anchor = '    const/4 v2, 0x5\n    if-ne v1, v2, :done'
    text = edit(text, '.method public static cmMarkPhoneExit(', lambda m: once(m, anchor, f"""    const/4 v2, 0x2
    if-eq v1, v2, :cm_post
{anchor}
    :cm_post"""))
    anchor = '    const/4 v1, 0x5\n    if-ne v0, v1, :no'
    text = edit(text, '.method public static cmPhoneExitPending(', lambda m: once(m, anchor, f"""    const/4 v1, 0x2
    if-eq v0, v1, :cm_check_mode
{anchor}
    :cm_check_mode"""))
    anchor = '    :original\n    invoke-static {}, LCarMoreProjectionRecovery;->phoneExited()V'
    text = once(text, anchor, f"""    :original
    const/4 v1, 0x2
    if-ne v0, v1, :other_mode
    const-string v0, "phone sent MD_EXIT"
    invoke-static {{v0}}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    invoke-static {{}}, L{REC};->cmStopWired()V
    goto :release
    :other_mode
    invoke-static {{}}, L{REC};->phoneExited()V""")
    # If the Activity has already gone, persist via the application context,
    # then share cmLeave's serialized teardown. Never start an Activity.
    def wired(body):
        reset = f'    invoke-static {{}}, L{REC};->cmResetPhoneExit()V'
        body = once(body, reset, '')
        body = once(body, '    if-eqz v0, :done', f"""    if-nez v0, :cm_visible
    sget-object v2, Lqn;->d:{CTX}
    const/4 v3, 0x0
    invoke-static {{v2, v3}}, {USB}->pause({CTX}Landroid/hardware/usb/UsbDevice;)V
    invoke-static {{}}, L{REC};->cancel()V
    goto :leave
    :cm_visible""")
        return once(body, '    :held\n', '    :held\n' + reset + '\n    if-eqz v0, :done\n')
    text = edit(text, '.method public static cmStopWired()', wired)
    anchor = '    invoke-static {}, Lcom/carmore/carlife/UsbCycle;->userStopped()Z'
    return edit(text, '.method public static cmChoose()', lambda m: once(m, anchor,
                f'    invoke-static {{}}, L{REC};->cmResetPhoneExit()V\n' + anchor))


def recovery(text):
    text = phone(text)
    anchor = f"""    if-eq v0, v1, :check
    const/4 v1, 0x2
    if-ne v0, v1, :no
    iget-boolean v0, p0, L{ACT};->cmUsbDialog:Z"""
    text = once(text, anchor, f"""    if-ne v0, v1, :cm_wired_dialog
    iget-boolean v0, p0, L{ACT};->cmWifiDialog:Z
    goto :cm_dialog_shown
    :cm_wired_dialog
    const/4 v1, 0x2
    if-ne v0, v1, :no
    iget-boolean v0, p0, L{ACT};->cmUsbDialog:Z
    :cm_dialog_shown""")
    # Keep the original wireless gate and also reject late wired link callbacks.
    anchor = '    :no\n    const/4 v0, 0x0\n    return v0'
    text = edit(text, '.method public static cmBlocked(I)Z', lambda m: once(m, anchor, f"""    :no
    const/4 v0, 0x2
    if-ne p0, v0, :other
    invoke-static {{}}, {USB}->blocked()Z
    move-result v0
    if-nez v0, :done
    invoke-static {{}}, L{REC};->cmPhoneExitPending()Z
    move-result v0
    return v0
    :other
    const/4 v0, 0x0
    return v0"""))
    anchor = f'    invoke-static {{v3, v2}}, {EXIT}->pause({CTX}Ljava/lang/String;)V'
    text = once(text, anchor, anchor + f'\n    invoke-static {{v3}}, {USB}->pauseWireless({CTX})V')
    extra = '\n'.join(
        f"    {'const/16' if what < 0x8000 else 'const'} v3, {what:#x}\n"
        "    invoke-virtual {v2, v3}, Landroid/os/Handler;->removeMessages(I)V"
        for what, _ in WIRED_STATUS[3:])
    text = edit(text, '.method public static cmStopWireless()', lambda m:
                once(m, '    :leave\n', extra + '\n    :leave\n'))
    anchor = f'    invoke-static {{v1, v2}}, {EXIT}->connected({CTX}Ljava/lang/String;)Z'
    text = once(text, anchor, anchor + f"""
    move-result v2
    if-eqz v2, :skip
    invoke-static {{v1}}, {USB}->wirelessReady({CTX})V""")
    return text + f"""
.method public static cmChooseTransport(I)V
    .locals 1
    const/4 v0, 0x1
    if-ne p0, v0, :wired
    sget-object v0, L{ACT};->P1:L{ACT};
    invoke-static {{v0}}, {USB}->chooseWireless({CTX})V
    return-void
    :wired
{CHOOSE}
    return-void
.end method
"""


def click(text):
    # Only wireless and the shared retry control need the selected mode.
    # 116's third button normalizes to USB in J and keeps the original path.
    for register in ('v0', 'p1'):
        select = f'    invoke-virtual {{p0, {register}, v1}}, Lac1;->J(IZ)V'
        anchor = CHOOSE + '\n' + select
        if register == 'p1':
            anchor = '    const/4 p1, 0x1\n\n    .line 52\n' + anchor
        call = f'    invoke-static {{{register}}}, L{REC};->cmChooseTransport(I)V'
        text = once(text, anchor, anchor.replace(CHOOSE, call))
    return text


def manual(text):
    anchor = CHOOSE + '\n    const/4 v0, 0x1'
    return once(text, anchor, f"""    const/4 v0, 0x1
    invoke-static {{v0}}, L{REC};->cmChooseTransport(I)V""")


def handler(text):
    # Drop only obsolete connection statuses. Keep loss, MD_EXIT, media and
    # desktop-switch messages intact. Do not conflate retry exhaustion with exit.
    old = 'Lcom/carmore/carlife/UsbCycle;->userStopped()Z'
    if text.count(old) != len(WIRED_STATUS):
        raise ValueError('Unexpected projection handler guards')
    return text.replace(old, 'Lcom/carmore/carlife/UsbCycle;->manualStop()Z')


def cleanup(text):
    # The selected waiting page can change while the old transport closes.
    # A queued wired selection must not win over a later tap on hotspot.
    anchor = '    if-ltz v1, :cond_1c'
    text = once(text, anchor, anchor + f"""
    if-nez v1, :cm_manual
    invoke-static {{}}, {USB}->blocked()Z
    move-result v0
    if-nez v0, :cond_1c
    :cm_manual""")
    anchor = f"""    iget v0, p0, L{REC}$Cleanup;->mode:I
    const/4 v3, 0x5
    if-ne v0, v3, :cm_existing_cleanup"""
    return once(text, anchor, f"""    invoke-static {{}}, {USB}->selectedWireless()Z
    move-result v0
    if-eqz v0, :cm_existing_cleanup""")


def manager(text):
    anchor = '    :cm_non_wireless'
    return once(text, anchor, anchor + f"""
    invoke-static {{}}, {USB}->blocked()Z
    move-result v0
    if-eqz v0, :cm_other_selected
    return-void
    :cm_other_selected""")


def patch(root: Path) -> set:
    changes = {SERVICE: service, CONNECT: connect, ACT: activity, REC: recovery,
               'ac1': click, 'r60': manual, 'r00': receiver, 'mv': handler,
               REC + '$Cleanup': cleanup, 'v00': manager}
    for name, change in changes.items():
        path = root / (name + '.smali')
        path.write_text(change(path.read_text()))
    return {name + '.smali' for name in changes}
