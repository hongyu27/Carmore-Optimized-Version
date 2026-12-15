"""121: a single early wake-up when the phone comes back in normal USB mode."""
from pathlib import Path

from usb118 import once


ENUM = 'Lcom/carmore/carlife/UsbEnumeration;'
DEVICE = 'Landroid/hardware/usb/UsbDevice;'
WAIT = '.method private static waitForAccessory(Landroid/hardware/usb/UsbManager;'+DEVICE+')V'


def patch(root: Path) -> set:
    path = root / 'CarMoreAoaStartup.smali'
    original = path.read_text()
    start = original.index(WAIT)
    old = original[start:original.index('.end method', start)]
    method = once(old, '    .registers 8', '    .registers 9')
    # Keep the deadline in v0/v1 and the per-wait observer in v6.
    anchor = '    add-long/2addr v0, v2'
    method = once(method, anchor, anchor + """
    new-instance v6, @enum
    invoke-direct {v6, p1}, @enum-><init>(@device)V""")
    anchor = '    invoke-virtual {p0}, Landroid/hardware/usb/UsbManager;->getDeviceList()Ljava/util/HashMap;'
    method = once(method, anchor, '    invoke-virtual {v6}, @enum->begin()V\n'+anchor)
    # Preserve the existing AOA branch. All normal devices are only observed;
    # an accessory later in the same snapshot must still win immediately.
    method = once(method, '    if-ne v4, v5, :cond_58', """    if-eq v4, v5, :cm_accessory
    const/4 v5, 0x0
    if-eqz v4, :cm_observe
    invoke-static {v3}, LCarMoreAoaStartup;->ignored(@device)Z
    move-result v5
    :cm_observe
    invoke-virtual {v6, v3, v4, v5}, @enum->observe(@deviceIZ)V
    goto :cond_58
    :cm_accessory""")
    method = once(method, """    :cond_59
    const-wide/16 v2, 0x12c""", """    :cond_59
    invoke-static {}, LCarMoreAoaStartup;->canScan()Z
    move-result v4
    if-eqz v4, :cond_7f
    invoke-virtual {v6}, @enum->wake()Z
    move-result v4
    if-eqz v4, :cm_wait
    const-string v4, "USB normal mode returned during AOA switch; rescan once"
    invoke-static {v4}, LCarMoreAoaStartup;->log(Ljava/lang/String;)V
    invoke-static {}, LCarMoreAoaStartup;->signalChange()V
    return-void

    :cm_wait
    const-wide/16 v2, 0x12c""")
    method = method.replace('@device', DEVICE).replace('@enum', ENUM)
    path.write_text(once(original, old, method))
    return {path.name}
