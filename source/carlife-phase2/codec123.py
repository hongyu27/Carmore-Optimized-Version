"""CarLife decoder ownership and cleanup, after video121. All B() callers hold H."""
from hashlib import sha256
from pathlib import Path

from render import CODEC, FRAME, TARGET, once
from video121 import HEALTH, OBJ

FIELD = 'Lb70;->b:' + CODEC
CLOSE = f'cmCloseCodec({CODEC}Z)V'

# Retain the original success log, with only fixed markers on vendor failures.
BRIDGE = f"""
.method private static {CLOSE}
    .locals 1
    invoke-static {{p0, p1}}, Lcom/carmore/carlife/CodecCleanup;->close({CODEC}Z)Ljava/lang/String;
    move-result-object v0
    if-eqz v0, :success
    invoke-static {{v0}}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    return-void

    :success
    if-eqz p1, :done
    const-string p0, "DecodeUtil"
    const-string v0, "unInitDecoder OK~"
    invoke-static {{p0, v0}}, Lta1;->e(Ljava/lang/String;Ljava/lang/String;)V
    :done
    return-void
.end method
"""


def replace_body(text, start, end, expected, replacement):
    i = text.index(start) + len(start)
    old = text[i:text.index(end, i)]
    if text.count(start) != 1 or sha256(old.encode()).hexdigest() != expected:
        raise ValueError('Unexpected decoder cleanup path in b70')
    return once(text, start+old, start+replacement)


def patch(root: Path) -> set:
    path = root / 'b70.smali'
    text = path.read_text(encoding='utf-8')
    # v0 is the same snapshot used by VideoHealth. First stop the display thread
    # as before. Detach only this codec, and do no field writes after close().
    start = f""".method public final B()V
    .registers 3
    invoke-static {{p0}}, {FRAME}->stop({TARGET})V
    iget-object v0, p0, {FIELD}
    invoke-static {{v0}}, {HEALTH}->stop({OBJ})V

"""
    text = replace_body(text, start, '.end method',
        '94fda40904667dc08bf517558f4f4308451252b9f470d347a6cbdb1e403e4900', f"""    invoke-virtual {{p0}}, Lb70;->A()V
    iget-object v1, p0, {FIELD}
    if-ne v0, v1, :done
    const/4 v1, 0x0
    iput-object v1, p0, {FIELD}
    iput-boolean v1, p0, Lb70;->I:Z
    iput v1, p0, Lb70;->r:I
    iput v1, p0, Lb70;->s:I
    iput v1, p0, Lb70;->n:I
    iput v1, p0, Lb70;->m:I
    if-eqz v0, :done
    const/4 v1, 0x1
    invoke-static {{v0, v1}}, Lb70;->{CLOSE}
    :done
    return-void
""")
    # A disconnect can clear the volatile producer even while j() holds H.
    # Never dereference a second lookup after testing the first one for null.
    text = once(text, """    :cond_78
    iget-object v8, p0, Lb70;->d:La70;""", "    :cond_78")
    text = once(text, """    if-eqz p1, :cond_1bc

    .line 439
    .line 440
    iget-object p1, p0, Lb70;->d:La70;""", """    if-eqz p1, :cond_1bc
    iget-boolean v0, p1, La70;->c:Z
    if-eqz v0, :cond_1bc""")
    # p3 still holds the published codec. Keep thread creation inside H and
    # route only worker setup failures to the existing exception handler.
    text = once(text, "    new-instance p1, Lk;", """    :try_end_before_worker
    .catchall {:try_start_19f .. :try_end_before_worker} :catchall_ab
    :try_start_worker
    new-instance p1, Lk;""")
    text = once(text, """    monitor-exit v6
    :try_end_1cf
    .catchall {:try_start_19f .. :try_end_1cf} :catchall_ab""", """    :try_end_worker
    .catch Ljava/lang/RuntimeException; {:try_start_worker .. :try_end_worker} :catch_18d
    .catchall {:try_start_worker .. :try_end_worker} :catchall_ab
    :try_start_worker_exit
    monitor-exit v6
    :try_end_1cf
    .catchall {:try_start_worker_exit .. :try_end_1cf} :catchall_ab""")

    # Creation failure sets p3=null. A failed configure/start leaves an unpublished
    # candidate in p3. Observer or worker setup may fail after publication and must
    # follow the normal stop path. No unconditional null write to the current field.
    text = replace_body(text, '    return-void\n\n    .line 470\n', '    .line 476',
        'f2a16c5ed81239c1acdfae8ac4c5c9f4ac8074f33d98436a450897773f4c8404', f"""    :goto_1d5
    if-eqz p3, :cond_1da
    :try_start_1d7
    iget-object v0, p0, {FIELD}
    if-ne v0, p3, :candidate
    invoke-virtual {{p0}}, Lb70;->B()V
    goto :cond_1da
    :candidate
    const/4 v0, 0x0
    invoke-static {{p3, v0}}, Lb70;->{CLOSE}
    :cond_1da
""")
    path.write_text(text + BRIDGE, encoding='utf-8')
    return {path.name}
