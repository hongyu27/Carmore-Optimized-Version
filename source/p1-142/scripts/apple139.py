"""Bounded direct music scheduling and receive statistics on the pinned 138 engine."""
from apple134 import APP, sha
from integrate import replace, method
import musicrx139
CONTROL='com/carmore/shaded/pp.smali'
PLAYER='com/shilapi/xcertplay/media/w.smali'
W='L'+PLAYER[:-6]+';'
EXTRA={APP+n+'.smali' for n in ('Music139','MusicRx139')}

def player(s):
    assert sha(s.encode())=='a3fb8ab63a5c6dc4a5e0bc116495d9508e334b88350818b854642125d98146f7'
    # Only after the normal threshold is met. v3 is dead before the t6 load.
    # The existing ready() and tail timers still bound the first wait.
    s=method(s,' A1([BII)V',lambda body:replace(body,'    if-eqz v3, :cond_13b\n\n    .line 302',f'''    if-nez v3, :refill139
    invoke-direct {{v0}}, {W}->music139()I
    move-result v3
    if-eqz v3, :cond_13b
    :refill139

    .line 302'''))
    # Already paused, waiting for data and queue is empty. v1:v2 holds time
    # since the last PCM write. Keep old 500ms tail on every other path.
    s=method(s,' b1()V',lambda body:replace(body,'    const-wide/32 v3, 0x1dcd6500',f'''    invoke-direct {{p0}}, {W}->music139()I
    move-result v3
    const/4 v4, 0x2
    if-ne v3, v4, :normal139
    const-wide/32 v3, 0x4c4b400
    goto :compare139
    :normal139
    const-wide/32 v3, 0x1dcd6500
    :compare139'''))
    # t6 is installed only for DIRECT + media + mapped MEDIA, using actual
    # capacity with one full write reserved. No per-packet work or allocation.
    return s+f'''
.method private final music139()I
    .locals 8
    iget-object v3, p0, {W}->t6:Lcom/shilapi/xcertplay/media/y;
    if-eqz v3, :off139
    iget-object v0, p0, {W}->H5:Lcom/carmore/shaded/w7;
    invoke-virtual {{v0}}, Lcom/carmore/shaded/w7;->l()I
    move-result v0
    const/16 v1, 0x66
    if-ne v0, v1, :off139
    iget v1, p0, {W}->p6:I
    iget v2, p0, {W}->r6:I
    if-lt v1, v2, :off139
    invoke-virtual {{v3}}, Lcom/shilapi/xcertplay/media/y;->b()I
    move-result v3
    iget v4, p0, {W}->a7:I
    iget-object v5, p0, {W}->J6:Ljava/util/concurrent/atomic/AtomicLong;
    invoke-virtual {{v5}}, Ljava/util/concurrent/atomic/AtomicLong;->get()J
    move-result-wide v5
    iget v7, p0, {W}->j7:I
    invoke-static/range {{v0 .. v7}}, Lcom/carmore/app/Music139;->policy(IIIIIJI)I
    move-result v0
    return v0
    :off139
    const/4 v0, 0x0
    return v0
.end method
'''

PATCHES={PLAYER:player, CONTROL:musicrx139.controller}
