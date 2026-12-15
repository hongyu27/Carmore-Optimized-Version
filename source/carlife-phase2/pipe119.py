"""Install the per-accessory Android USB transport over the generation guards from 118."""
from pathlib import Path

from usb118 import once
from usb_io import USB, EP

PIPE = 'Lcom/carmore/carlife/UsbPipe;'
GUARD = PIPE[:-1]+'$Guard;'
EVENTS = PIPE[:-1]+'$Events;'
BRIDGE = 'LCarMoreAoaTransport;'


def bridge(text):
    text = once(text, '# direct methods', '.implements '+EVENTS+'\n\n# direct methods')
    return text + """
.method public constructor <init>()V
    .locals 0
    invoke-direct {p0}, Ljava/lang/Object;-><init>()V
    return-void
.end method

.method public final active()Z
    .locals 2
    sget v0, Lv00;->p:I
    const/4 v1, 0x2
    if-ne v0, v1, :inactive
    invoke-static {}, LCarMoreProjectionRecovery;->canAcceptLink()Z
    move-result v0
    return v0
    :inactive
    const/4 v0, 0x0
    return v0
.end method

.method public final event(Ljava/lang/String;)V
    .locals 0
    invoke-static {p1}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    return-void
.end method

# Run after release on the background cleanup worker, never inside the USB lock.
# Compare the device path locally. Only a fixed status string is logged.
.method public static reportPresence(Landroid/hardware/usb/UsbManager;Landroid/hardware/usb/UsbDevice;)V
    .locals 3
    if-eqz p0, :unknown
    if-eqz p1, :unknown
    :try_presence
    invoke-virtual {p0}, Landroid/hardware/usb/UsbManager;->getDeviceList()Ljava/util/HashMap;
    move-result-object v0
    invoke-virtual {p1}, Landroid/hardware/usb/UsbDevice;->getDeviceName()Ljava/lang/String;
    move-result-object v1
    invoke-virtual {v0, v1}, Ljava/util/HashMap;->get(Ljava/lang/Object;)Ljava/lang/Object;
    move-result-object v0
    check-cast v0, Landroid/hardware/usb/UsbDevice;
    if-eqz v0, :gone
    invoke-virtual {p1}, Landroid/hardware/usb/UsbDevice;->getVendorId()I
    move-result v1
    invoke-virtual {v0}, Landroid/hardware/usb/UsbDevice;->getVendorId()I
    move-result v2
    if-ne v1, v2, :gone
    invoke-virtual {p1}, Landroid/hardware/usb/UsbDevice;->getProductId()I
    move-result v1
    invoke-virtual {v0}, Landroid/hardware/usb/UsbDevice;->getProductId()I
    move-result v2
    if-ne v1, v2, :gone
    invoke-virtual {p0, v0}, Landroid/hardware/usb/UsbManager;->hasPermission(Landroid/hardware/usb/UsbDevice;)Z
    move-result v1
    :end_presence
    .catch Ljava/lang/RuntimeException; {:try_presence .. :end_presence} :unavailable
    if-eqz v1, :denied
    const-string v0, "usb123 after release present=yes permission=yes"
    goto :report
    :denied
    const-string v0, "usb123 after release present=yes permission=no"
    goto :report
    :gone
    const-string v0, "usb123 after release previous accessory absent or changed"
    goto :report
    :unavailable
    move-exception v0
    :unknown
    const-string v0, "usb123 after release state=unknown"
    :report
    invoke-static {v0}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    return-void
.end method
"""


def cleanup(text):
    return once(text, '    invoke-virtual {v0}, Ln;->h()V', """    invoke-static {}, Lo;->j()Lo;
    move-result-object v2
    iget-object v3, v2, Lo;->b:Landroid/hardware/usb/UsbManager;
    iget-object v4, v2, Lo;->d:Landroid/hardware/usb/UsbDevice;
    invoke-virtual {v0}, Ln;->h()V
    invoke-static {v3, v4}, LCarMoreAoaTransport;->reportPresence(Landroid/hardware/usb/UsbManager;Landroid/hardware/usb/UsbDevice;)V""")


def lifecycle(text):
    # Both sites are inside the 116 host monitor, after the ownership checks.
    publish = f'    iput-object p5, p0, Lo;->f:{USB}'
    text = once(text, publish, f"""    new-instance v6, {BRIDGE}
    invoke-direct {{v6}}, {BRIDGE}-><init>()V
    invoke-static {{p5, p3, p4, v6}}, {PIPE}->begin({USB}{EP}{EP}{EVENTS})V
""" + publish)
    close = f'    iput-object v2, p0, Lo;->f:{USB}'
    return once(text, close, f'    invoke-static {{v0}}, {PIPE}->end({USB})V\n'+close)


def reader(text):
    text = once(text, '# instance fields', '.implements '+GUARD+'\n\n# instance fields')
    anchor = '.method public final cmRead(I[B)I\n    .locals 2'
    text = once(text, anchor, anchor.replace('.locals 2','.locals 3'))
    # X is the dedicated header buffer. A valid body can also be exactly eight bytes.
    anchor = f"""    invoke-static {{v0, v1, p2, p1}}, {BRIDGE}->transfer({USB}{EP}[BI)I
    move-result v0"""
    return once(text, anchor, f"""    iget-object v2, p0, Ll;->X:[B
    if-ne p2, v2, :cm_payload
    invoke-static {{v0, v1, p2, p1, p0}}, {PIPE}->header({USB}{EP}[BI{GUARD})I
    move-result v0
    const/4 v2, -0x2
    if-ne v0, v2, :cm_verify
    const-string v2, "usb incomplete or invalid header"
    invoke-virtual {{p0, v2}}, Ll;->cmFail(Ljava/lang/String;)V
    goto :stale
    :cm_payload
    invoke-static {{v0, v1, p2, p1, p0}}, {PIPE}->body({USB}{EP}[BI{GUARD})I
    move-result v0
    :cm_verify""")


def writer(text):
    # Keep the USB monitor. Share ONE deadline across both parts of the write.
    start = '    const/16 v2, 0x8\n\n    invoke-static {v0, v1, p2, v2}, '+BRIDGE+'->transfer('
    end = '    :goto_16\n    monitor-exit p0'
    old = text[text.index(start):text.index(end,text.index(start))]
    if old.count(BRIDGE+'->transfer(') != 2 or 'add-int/2addr v2, p1' not in old:
        raise ValueError('Wrong 116 USB output method')
    return once(text, old, f"""    invoke-static {{v0, v1, p2, p3, p1}}, {PIPE}->write({USB}{EP}[B[BI)I
    move-result v2

""")


def patch(root: Path) -> set:
    edits = {'l.smali': reader, 'o.smali': writer, 'CarMoreAoaTransport.smali': bridge,
             'CarMoreAoaStartup.smali': lifecycle, 'CarMoreProjectionRecovery$Cleanup.smali': cleanup}
    output = {name: edit((root/name).read_text()) for name,edit in edits.items()}
    for name, content in output.items():
        (root/name).write_text(content)
    return set(output)
