"""Wire the 136 timestamps into the exact 135 wired controller/bridge/counter."""
from hashlib import sha256
from pathlib import Path

CONTROLLER = 'com/carmore/shaded/pp.smali'
COUNTER = 'com/carmore/shaded/rg1.smali'
BRIDGE = 'com/shilapi/xcertplay/transport/NcmUsbBridge.smali'
P = 'Lcom/carmore/shaded/pp;'
C = 'Lcom/carmore/shaded/rg1;'
B = 'Lcom/shilapi/xcertplay/transport/NcmUsbBridge;'
N = 'Lcom/carmore/app/Ncm136;'
TEMPLATE = Path(__file__).resolve().parents[1] / 'apple/Ncm136.smali'
HASHES = {
    CONTROLLER:'08314c8c498c2fa8fa09d287458bdbae99ae6983a37e867b1fbd483c938b1aa7',
    COUNTER:'90ca7447c17f3216c8f80316d36ab18faf3fb01072b085e977111b5b6b214f2a',
    BRIDGE:'9feb49ef40a083cfce16040aee9f2a53b3e5c6e229c13e4ba7362de05123a13c',
}


def checked(source, path, anchor, visibility='private'):
    if sha256(source.encode()).hexdigest() != HASHES[path] or source.count(anchor) != 1:
        raise ValueError('Unexpected 135 source: ' + path)
    return source.replace(anchor, '.field ' + visibility + ' volatile ncm136:' + N + '\n\n' + anchor)


def insert(s, signature, anchor, block, *, before=False):
    start = s.index(' ' + signature + '(')
    end = s.index('.end method', start)
    if s.count(anchor, start, end) != 1:
        raise ValueError('Ambiguous NCM observer site: ' + anchor)
    pos = s.index(anchor, start, end)
    if before:
        return s[:pos] + block + '\n' + s[pos:]
    pos += len(anchor)
    return s[:pos] + '\n' + block + s[pos:]


def controller(source):
    s = checked(source, CONTROLLER, '.field private volatile air135Seen:')
    # v1 is the controller and v3 the prepared NCM bridge. Bind before attach()
    # starts any network I/O. Use the actual chosen listener port, not a default.
    s = insert(s, 'Y5', '    invoke-direct {v1, v3, v0}, '+P+'->a3('+B+'[B)Z',
               '    invoke-direct {v1, v3}, '+P+'->ncm136Arm('+B+')V', before=True)
    s = insert(s, 'Y5', '    invoke-direct/range {v13 .. v18}, Lcom/carmore/shaded/bu0;-><init>(Ljava/util/List;ILjava/lang/String;Ljava/lang/String;Ljava/lang/String;)V',
               '    invoke-direct {v1, v15}, '+P+'->ncm136Port(I)V')
    s = insert(s, 'air135Mark', '    invoke-virtual {v2, v1, v3}, Lcom/carmore/app/CarPlayDiagnostics;->event(Landroid/content/Context;Ljava/lang/String;)V',
               '    invoke-direct {p0, p1}, '+P+'->ncm136Sample(I)V')
    # The wired control loop may end before TCP acceptance or the watchdog.
    s = insert(s, 'Y5', '    :goto_256', '    const/16 v0, 0x200\n    invoke-direct {v1, v0}, '+P+'->ncm136Sample(I)V')
    return s + '\n' + TEMPLATE.read_text(encoding='utf-8')


def counter(source):
    s = checked(source, COUNTER, '.field private final a:Lcom/carmore/shaded/jg0;', 'public')
    # b is the existing complete-frame count, v2 still contains the long 1.
    # All scratch values are dead here. No allocations or logging inside the lock.
    s = insert(s, 'c', '    iput-wide v0, p0, '+C+'->b:J', f'''    cmp-long v0, v0, v2
    if-nez v0, :after136In
    iget-object v0, p0, {C}->ncm136:{N}
    if-eqz v0, :after136In
    invoke-virtual {{v0}}, {N}->inbound()V
    :after136In''')
    # p1 is now the already-parsed destination Integer for a SYN without ACK.
    # Do not retain the frame or inspect additional fields.
    return insert(s, 'c', '    if-eqz p1, :cond_c5', f'''    iget-object v0, p0, {C}->ncm136:{N}
    if-eqz v0, :after136Syn
    invoke-virtual {{v0, p1}}, {N}->request(Ljava/lang/Integer;)V
    :after136Syn''')


def bridge(source):
    s = checked(source, BRIDGE, '.field private bulkOutAccepted:Z')
    # Only enter these probes on the original not-yet-ready branch. Once ready
    # there is no extra work in the regular bulk OUT path.
    s = insert(s, 'send', '    :cond_30', f'''    iget v6, p0, {B}->notReadyFrames:I
    if-nez v6, :after136Out
    iget-object v6, p0, {B}->ncm136:{N}
    if-eqz v6, :after136Out
    invoke-virtual {{v6}}, {N}->outbound()V
    :after136Out''')
    s = insert(s, 'send', '    iput p1, p0, '+B+'->notReadyFrames:I', f'''    iget-object v3, p0, {B}->ncm136:{N}
    if-eqz v3, :after136Miss
    iput p1, v3, {N}->misses:I
    :after136Miss''')
    s = insert(s, 'send', '    iput-object v3, p0, '+B+'->linkOpenedAtNanos:Ljava/lang/Long;', f'''    iget-object v4, p0, {B}->ncm136:{N}
    if-eqz v4, :after136Ready
    invoke-virtual {{v4, v3}}, {N}->positive(Ljava/lang/Long;)V
    :after136Ready''')
    return s + f'''
.method public final ncm136Arm({N})V
    .locals 1
    iget-object v0, p0, {B}->traffic:{C}
    iput-object p1, v0, {C}->ncm136:{N}
    iput-object p1, p0, {B}->ncm136:{N}
    return-void
.end method
'''


PATCHES = {CONTROLLER:controller, COUNTER:counter, BRIDGE:bridge}


def apply(root: Path) -> None:
    files = {root / name: change((root / name).read_text(encoding='utf-8')) for name, change in PATCHES.items()}
    for file, content in files.items():
        file.write_text(content, encoding='utf-8')
