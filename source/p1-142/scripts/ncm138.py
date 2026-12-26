"""Observe the 137 wired bridge at its existing queue/complete/parse boundaries."""
import re
from hashlib import sha256
from pathlib import Path

CONTROLLER = 'com/carmore/shaded/pp.smali'
BRIDGE = 'com/shilapi/xcertplay/transport/NcmUsbBridge.smali'
P = 'Lcom/carmore/shaded/pp;'
B = 'Lcom/shilapi/xcertplay/transport/NcmUsbBridge;'
N = 'Lcom/carmore/app/Ncm138;'
D = 'Lcom/carmore/app/CarPlayDiagnostics;'
HASHES = {
    'ncm136Arm': 'cbd5821bc20cdbefd951b1aee0db5274d1924cf18ca70ee5cad1e0039927a469',
    'ncm136Sample': 'ba0172787af3ff49373389a4e2471aeedf4939776f443cf74dc82022154bfca0',
    'readChunk': '081bd3319f4ce2ca9244b22de0a2f936c9f56e73db34583f8e96a3dd8e67c600',
    'drainFrames': 'bc729bfb9ab0677484bbefb2ec4d15789a889e9416269d755335ba310bf0bf0e',
    'send': 'c3841353c28208c415a8fb5b2c9f152941b0585c2b381cf866e6ca8a3db88b6c',
}


def edit(source, name, insertions):
    match, = re.finditer(r'(?ms)^\.method [^\n]* ' + name + r'\(.*?^\.end method', source)
    method = match[0]
    if sha256(method.encode()).hexdigest() != HASHES[name]:
        raise ValueError('Unexpected NCM baseline: ' + name)
    for anchor, addition in insertions:
        if method.count(anchor) != 1:
            raise ValueError('Unexpected NCM site: ' + anchor)
        method = method.replace(anchor, anchor + '\n' + addition)
    return source[:match.start()] + method + source[match.end():]


def fields(source, additions):
    marker = '.field private volatile ncm136:Lcom/carmore/app/Ncm136;'
    if source.count(marker) != 1 or ' ncm138:' in source:
        raise ValueError('Unexpected NCM fields')
    return source.replace(marker, marker + '\n\n' + additions)


def controller(source):
    s = fields(source, '.field private volatile ncm138:' + N)
    # Stay within the two existing diagnostic-only catchall regions on pp.
    # The arm callback runs before attaching the bridge and starting I/O.
    s = edit(s, 'ncm136Arm', [
        ('    iput-object v0, p0, ' + P + '->ncm136:Lcom/carmore/app/Ncm136;', f'''    new-instance v0, {N}
    invoke-direct {{v0}}, {N}-><init>()V
    invoke-virtual {{p1, v0}}, {B}->ncm138Arm({N})V
    iput-object v0, p0, {P}->ncm138:{N}''')])
    return edit(s, 'ncm136Sample', [
        ('    invoke-virtual {v2, v1, v0}, ' + D + '->event(Landroid/content/Context;Ljava/lang/String;)V', f'''    iget-object v0, p0, {P}->ncm138:{N}
    if-eqz v0, :done138
    iget-object v1, p0, {P}->a7:Ljava/lang/Long;
    invoke-virtual {{v0, p1, v1}}, {N}->sample(ILjava/lang/Long;)Ljava/lang/String;
    move-result-object v0
    if-eqz v0, :done138
    iget-object v1, p0, {P}->S5:Landroid/content/Context;
    invoke-virtual {{v2, v1, v0}}, {D}->event(Landroid/content/Context;Ljava/lang/String;)V
    :done138''')])


def bridge(source):
    s = fields(source, '.field private volatile ncm138:' + N + '\n\n.field private volatile ncm138Read:' + N)
    # v10 is unused until the queue policy constructs its callback. When
    # readQueued is true it passes through, otherwise refresh after acceptance.
    # Timeout leaves the request queued. An empty completion instead clears it.
    s = edit(s, 'readChunk', [
        ('    invoke-direct {p0}, ' + B + '->checkOpen()V', f'''    iget-object v10, p0, {B}->ncm138Read:{N}
    if-eqz v10, :entered138
    invoke-virtual {{v10}}, {N}->reading()V
    :entered138'''),
        ('    iput-boolean v1, p0, ' + B + '->readQueued:Z', f'''    iget-object v10, p0, {B}->ncm138Read:{N}
    if-eqz v10, :queued138
    invoke-virtual {{v10}}, {N}->accepted()V
    :queued138'''),
        ('    if-gtz p2, :cond_fe', f'''    if-eqz v10, :empty138
    invoke-virtual {{v10}}, {N}->empty()V
    :empty138'''),
        ('    :cond_fe', f'''    if-eqz v10, :raw138
    invoke-virtual {{v10}}, {N}->positive()V
    :raw138'''),
        ('    :catch_128', f'''    if-eqz v10, :goto_128
    invoke-virtual {{v10}}, {N}->timedOut()V''')])
    # v4 is dead after parse() and reset by hasNext(). The complete frame
    # measurement remains in the original Ncm136 traffic counter at dequeue.
    s = edit(s, 'drainFrames', [
        ('    .line 101\n    move-result-object v3', f'''    iget-object v4, p0, {B}->ncm138Read:{N}
    if-eqz v4, :parsed138
    invoke-virtual {{v4}}, {N}->parsed()V
    const/4 v4, 0x0
    iput-object v4, p0, {B}->ncm138Read:{N}
    :parsed138''')])
    # v3 is scratch on this original not-yet-ready branch only.
    s = edit(s, 'send', [
        ('    iput p1, v3, Lcom/carmore/app/Ncm136;->misses:I', f'''    iget-object v3, p0, {B}->ncm138:{N}
    if-eqz v3, :miss138
    invoke-virtual {{v3}}, {N}->missed()V
    :miss138''')])
    return s + f'''
.method public final ncm138Arm({N})V
    .locals 0
    iput-object p1, p0, {B}->ncm138:{N}
    iput-object p1, p0, {B}->ncm138Read:{N}
    return-void
.end method
'''


PATCHES = {CONTROLLER: controller, BRIDGE: bridge}


def patch(root: Path) -> None:
    root = Path(root)
    sources = {root / name: change((root / name).read_text(encoding='utf-8'))
               for name, change in PATCHES.items()}
    for path, content in sources.items():
        path.write_text(content, encoding='utf-8')
