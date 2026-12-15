"""Read-only decoder observations, applied after render.py and phone119.py."""
from pathlib import Path
from render import ACTIVITY, CODEC, FRAME, INFO, SURFACE, TARGET, once

HEALTH = 'Lcom/carmore/carlife/VideoHealth;'
OBJ = 'Ljava/lang/Object;'
SAMPLE = f'Lb70;->cmVideoSample({CODEC}Z)V'

# Only the input path can produce a diagnostic. Neither the display thread nor
# VideoHealth holds a lock while writing to the original diagnostic queue.
BRIDGE = f"""
.method private final cmVideoSample({CODEC}Z)V
    .locals 1
    :try_video
    iget-object v0, p0, Lb70;->b:{CODEC}
    if-ne v0, p1, :done
    iget-boolean v0, p0, Lb70;->J:Z
    if-nez v0, :inactive
    sget-object v0, Lr00;->k:Lr00;
    if-eqz v0, :inactive
    iget-boolean v0, v0, Lr00;->i:Z
    if-eqz v0, :inactive
    sget-object v0, L{ACTIVITY};->P1:L{ACTIVITY};
    if-eqz v0, :inactive
    iget-boolean v0, v0, L{ACTIVITY};->j1:Z
    if-nez v0, :inactive
    invoke-static {{p1, p2}}, {HEALTH}->sample({OBJ}Z)Ljava/lang/String;
    move-result-object v0
    if-eqz v0, :done
    invoke-static {{v0}}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    goto :done
    :inactive
    invoke-static {{}}, {HEALTH}->pause()V
    :end_video
    .catch Ljava/lang/RuntimeException; {{:try_video .. :end_video}} :ignore
    :done
    return-void
    :ignore
    move-exception v0
    return-void
.end method
"""


def patch(root: Path) -> set:
    decoder = root / 'b70.smali'
    activity = root / (ACTIVITY + '.smali')
    text = decoder.read_text(encoding='utf-8')
    page = activity.read_text(encoding='utf-8')
    start = f'    invoke-static {{p0, p3, v0}}, {FRAME}->start({TARGET}{CODEC}{SURFACE})V'
    text = once(text, start, start+f'\n    invoke-static {{p3, v0}}, {HEALTH}->start({OBJ}{OBJ})V')
    for name, total in [('B',3),('e',6)]:
        anchor = (f'.method public final {name}()V\n    .registers {total}\n'
                  f'    invoke-static {{p0}}, {FRAME}->stop({TARGET})V')
        text = once(text, anchor, anchor+f"""
    iget-object v0, p0, Lb70;->b:{CODEC}
    invoke-static {{v0}}, {HEALTH}->stop({OBJ})V""")
    pause = f'    invoke-static {{}}, {FRAME}->pause()V'
    page = once(page, pause, pause+f'\n    invoke-static {{}}, {HEALTH}->pause()V')

    # v3 is the original constant 1 in l(). q increments only after a successful
    # nonempty queue, not the empty return of an oversized input buffer.
    accepted = '    iput p1, p0, Lb70;->q:I\n    :try_end_222'
    text = once(text, accepted, accepted.replace('    :try_end_222',
                f'    invoke-direct {{p0, v5, v3}}, {SAMPLE}\n    :try_end_222'))
    # v0 and v2 are dead here. Keep the existing threshold and reset unchanged.
    busy = '    invoke-virtual {p0}, Lb70;->t()V'
    text = once(text, busy, f"""    iget-object v0, p0, Lb70;->b:{CODEC}
    const/4 v2, 0x0
    invoke-direct {{p0, v0, v2}}, {SAMPLE}
""" + busy)

    # The FirstFrame ticket is dead after after(). Both BufferInfo fields are
    # final. Read just the flags, never the frame contents or a buffer handle.
    for codec, render, temp, field in [('v5','v8','v9','U'),('p1','v0','v3','V')]:
        anchor = f'    invoke-static {{{temp}}}, {FRAME}->after({OBJ})V'
        text = once(text, anchor, anchor+f"""
    iget-object {temp}, p0, Lb70;->{field}:{INFO}
    iget {temp}, {temp}, {INFO}->flags:I
    invoke-static {{{codec}, {render}, {temp}}}, {HEALTH}->released({OBJ}ZI)V""")
    decoder.write_text(text + BRIDGE, encoding='utf-8')
    activity.write_text(page, encoding='utf-8')
    return {decoder.name, activity.relative_to(root).as_posix()}
