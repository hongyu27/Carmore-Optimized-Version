"""CarLife 116 decoder. Keep both release calls, buffer handling and QA counters intact."""
from hashlib import sha256

ACTIVITY = "com/baidu/carlifevehicle/CarlifeActivity"
FRAME = "Lcom/carmore/carlife/FirstFrame;"
TARGET = "Lcom/carmore/carlife/FirstFrame$Target;"
CODEC = "Landroid/media/MediaCodec;"
SURFACE = "Landroid/view/Surface;"
INFO = "Landroid/media/MediaCodec$BufferInfo;"

BRIDGE = f"""
.method public final carLifeCanPresent({CODEC}{SURFACE})Z
    .locals 2
    iget-object v0, p0, Lb70;->b:{CODEC}
    if-ne v0, p1, :no
    if-nez p2, :check_surface
    sget-boolean v0, Lb70;->b0:Z
    if-eqz v0, :no
    goto :check_state
    :check_surface
    iget-object v0, p0, Lb70;->c:{SURFACE}
    if-ne v0, p2, :no
    :check_state
    iget-boolean v0, p0, Lb70;->I:Z
    if-nez v0, :no
    iget-boolean v0, p0, Lb70;->J:Z
    if-nez v0, :no
    sget-object v0, Lr00;->k:Lr00;
    if-eqz v0, :no
    iget-boolean v0, v0, Lr00;->i:Z
    if-eqz v0, :no
    sget-object v0, L{ACTIVITY};->P1:L{ACTIVITY};
    if-eqz v0, :no
    iget-boolean v1, v0, L{ACTIVITY};->j1:Z
    if-nez v1, :no
    invoke-virtual {{v0}}, Landroid/app/Activity;->isFinishing()Z
    move-result v1
    if-nez v1, :no
    invoke-virtual {{v0}}, Landroid/app/Activity;->isDestroyed()Z
    move-result v1
    if-nez v1, :no
    const/4 v0, 0x1
    return v0
    :no
    const/4 v0, 0x0
    return v0
.end method

.method public final carLifePresent()V
    .locals 1
    const/16 v0, 0x7d4
    invoke-static {{v0}}, Lui1;->a(I)V
    const/4 v0, 0x0
    iput v0, p0, Lb70;->o:I
    iput v0, p0, Lb70;->m:I
    const/4 v0, 0x1
    iput-boolean v0, p0, Lb70;->I:Z
    return-void
.end method
"""


def once(text, old, new):
    if text.count(old) != 1:
        raise ValueError(f"Expected one 116 render site for {old[:90]!r}")
    return text.replace(old, new)


def observe(text, codec, index, render, temp, field):
    # v9 in l() and v3 in o() are dead across their respective release calls.
    release = f"    invoke-virtual {{{codec}, {index}, {render}}}, {CODEC}->releaseOutputBuffer(IZ)V"
    return once(text, release, f"""    iget-object {temp}, p0, Lb70;->{field}:{INFO}
    invoke-static {{{codec}, {render}, {temp}}}, {FRAME}->before({CODEC}Z{INFO})Ljava/lang/Object;
    move-result-object {temp}
{release}
    invoke-static {{{temp}}}, {FRAME}->after(Ljava/lang/Object;)V""")


def replace_threshold(text, start, end, fingerprint):
    # Check the complete old threshold, message, log and flag updates before removing.
    if text.count(start) != 1:
        raise ValueError(f"Unexpected 116 threshold site {start!r}")
    i = text.index(start)
    old = text[i:text.index(end, i)]
    if sha256(old.encode()).hexdigest() != fingerprint:
        raise ValueError(f"Unexpected 116 threshold body {start!r}")
    return once(text, old, start.splitlines()[0] + "\n    nop\n")


def patch(root):
    decoder = root / 'b70.smali'
    activity = root / (ACTIVITY + '.smali')
    text = decoder.read_text(encoding='utf-8')
    page = activity.read_text(encoding='utf-8')
    text = once(text, '# static fields', f'.implements {TARGET}\n\n# static fields')
    publish = f'    iput-object p3, p0, Lb70;->b:{CODEC}'
    text = once(text, publish, publish +
                f'\n    invoke-static {{p0, p3, v0}}, {FRAME}->start({TARGET}{CODEC}{SURFACE})V')
    first_input = '    iput-boolean v2, p0, Lb70;->I:Z'
    text = once(text, first_input, first_input +
                f'\n    invoke-static {{p0}}, {FRAME}->firstInput({TARGET})V')
    for method, registers in [('B', 3), ('e', 6)]:
        entry = f'.method public final {method}()V\n    .registers {registers}'
        text = once(text, entry, entry + f'\n    invoke-static {{p0}}, {FRAME}->stop({TARGET})V')
    pause = f'    .line 6\n    iput-boolean v1, p0, L{ACTIVITY};->j1:Z'
    page = once(page, pause, pause + f'\n    invoke-static {{}}, {FRAME}->pause()V')

    text = observe(text, 'v5', 'v0', 'v8', 'v9', 'U')
    text = observe(text, 'p1', 'p2', 'v0', 'v3', 'V')
    text = replace_threshold(text, '    :goto_179\n    iget v0, p0, Lb70;->r:I',
                             '    :try_end_1c3\n',
                             '5a8e5fd97e326686b9eb28e1be459492cf087e660250185ac6548f93e0198e6b')
    text = replace_threshold(text, '    :goto_39\n    iget p2, p0, Lb70;->r:I',
                             '    :try_end_83\n',
                             '0818fb9fe0ebf40fe45c4edb6167629d61472bc691976fb009366ea84b417cd9')
    decoder.write_text(text + BRIDGE, encoding='utf-8')
    activity.write_text(page, encoding='utf-8')
    return {decoder.name, activity.relative_to(root).as_posix()}
