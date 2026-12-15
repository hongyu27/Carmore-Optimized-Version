"""CarLife 116 (baksmali 2.5.2): guard only the touch manager and its two dispatch sites."""
import hashlib

VIEW = "Landroid/view/View;"
EVENT = "Landroid/view/MotionEvent;"
GUARD = "Lcom/carmore/carlife/TouchGuard;"
ACTIVITY = "com/baidu/carlifevehicle/CarlifeActivity"
ROUTE = f"Lqb2;->cmRoute({EVENT}Z{VIEW})V"
LISTENER = f"onTouch({VIEW}{EVENT})Z"

# The original wire writers, click timers, gesture detector and send queue stay intact.
MAP = f""".method public final e(FZ)I
    .locals 4
    if-eqz p2, :vertical
    iget v0, p0, Lqb2;->I0:I
    iget v1, p0, Lqb2;->K0:I
    iget v2, p0, Lqb2;->E0:I
    iget v3, p0, Lqb2;->G0:I
    goto :map
    :vertical
    iget v0, p0, Lqb2;->J0:I
    iget v1, p0, Lqb2;->L0:I
    iget v2, p0, Lqb2;->F0:I
    iget v3, p0, Lqb2;->H0:I
    :map
    invoke-static {{p1, v0, v1, v2, v3}}, {GUARD}->pixel(FIIII)I
    move-result v0
    return v0
.end method

.method public final cmRoute({EVENT}Z{VIEW})V
    .locals 11
    iget-object v0, p0, Lqb2;->cmGuard:{GUARD}
    move-object v1, p1
    move-object v2, p3
    iget v3, p0, Lqb2;->I0:I
    iget v4, p0, Lqb2;->J0:I
    iget v5, p0, Lqb2;->K0:I
    iget v6, p0, Lqb2;->L0:I
    iget v7, p0, Lqb2;->E0:I
    iget v8, p0, Lqb2;->F0:I
    iget v9, p0, Lqb2;->G0:I
    iget v10, p0, Lqb2;->H0:I
    invoke-virtual/range {{v0 .. v10}}, {GUARD}->filter({EVENT}{VIEW}IIIIIIII){EVENT}
    move-result-object v0
    if-eqz v0, :done
    :try_start
    if-eqz p2, :legacy
    invoke-virtual {{p0, v0}}, Lqb2;->f({EVENT})V
    goto :release
    :legacy
    iget-object v1, p0, Lqb2;->M0:Landroid/view/GestureDetector;
    if-eqz v1, :release
    invoke-virtual {{v1, v0}}, Landroid/view/GestureDetector;->onTouchEvent({EVENT})Z
    :try_end
    .catchall {{:try_start .. :try_end}} :failed
    :release
    if-eq v0, p1, :done
    invoke-virtual {{v0}}, {EVENT}->recycle()V
    :done
    return-void
    :failed
    move-exception v1
    if-eq v0, p1, :rethrow
    invoke-virtual {{v0}}, {EVENT}->recycle()V
    :rethrow
    throw v1
.end method
"""

TOUCH = f""".method public final {LISTENER}
    .locals 2
    invoke-static {{}}, Lqb2;->c()Lqb2;
    move-result-object v0
    sget-boolean v1, Lqb2;->R0:Z
    const/4 p1, 0x0
    invoke-virtual {{v0, p2, v1, p1}}, {ROUTE}
    const/4 v0, 0x1
    return v0
.end method
"""


def _once(text, old, new):
    if text.count(old) != 1:
        raise ValueError(f"unexpected touch site count for {old[:60]!r}")
    return text.replace(old, new, 1)


def _method(text, name, digest):
    start = ".method public final " + name + "\n"
    if text.count(start) != 1:
        raise ValueError(f"missing or duplicated touch method {name}")
    begin = text.index(start)
    method = text[begin:text.index(".end method\n", begin) + len(".end method\n")]
    if hashlib.sha256(method.encode()).hexdigest() != digest:
        raise ValueError(f"expected original 116 method {name}")
    return method


def patch(root):
    activity = ACTIVITY + ".smali"
    updates = {p: (root / p).read_text(encoding="utf-8")
               for p in ("qb2.smali", "mb2.smali", activity)}
    manager = updates["qb2.smali"]
    original = _method(manager, "e(FZ)I", "e64a02ae781a46176a3efc8e309a47339b088acf23477ff1dde0e4bb3fd0deb1")
    manager = _once(manager, original, MAP)
    manager = _once(manager, "# instance fields\n", f"# instance fields\n.field private final cmGuard:{GUARD}\n\n")
    init = "    iput-object v0, p0, Lqb2;->d:Ljava/util/ArrayDeque;"
    manager = _once(manager, init, init + f"""
    new-instance v0, {GUARD}
    invoke-direct {{v0}}, {GUARD}-><init>()V
    iput-object v0, p0, Lqb2;->cmGuard:{GUARD}""")

    # Preserve the manager's alternate legacy listener including its null-detector handling.
    old = _method(manager, LISTENER, "ad12e2a982f6fb7eccb87972353bcef9b4407ca925695d6043ab94eef787835c")
    new = _once(old, "    .registers 3", "    .locals 1")
    new = _once(new, f"    invoke-virtual {{p1, p2}}, Landroid/view/GestureDetector;->onTouchEvent({EVENT})Z",
                f"""    const/4 v0, 0x0
    const/4 p1, 0x0
    invoke-virtual {{p0, p2, v0, p1}}, {ROUTE}""")
    updates["qb2.smali"] = _once(manager, old, new)

    listener = updates["mb2.smali"]
    old = _method(listener, LISTENER, "9ba1fd543d58b4bd9751cde9d2c7eee98dbc3e733a1453ddf4e1590cb7e5e3aa")
    updates["mb2.smali"] = _once(listener, old, TOUCH)

    # The activity receives window-relative coordinates. Only touch the projection
    # listener loop. Preserve disconnected UI handling and Activity.onTouchEvent.
    shell = updates[activity]
    old = _method(shell, f"onTouchEvent({EVENT})Z", "f079d4ea8e6b8e39fa356b91643809cd7d02592767ffbea11a1c5a9ff403fee5")
    new = _once(old, f"    invoke-virtual {{v5, p1}}, Lqb2;->f({EVENT})V", f"""    const/4 v6, 0x1
    iget-object v7, p0, L{ACTIVITY};->a1:Landroid/view/ViewGroup;
    invoke-virtual {{v5, p1, v6, v7}}, {ROUTE}""")
    new = _once(new, "    iget-object v5, v5, Lqb2;->M0:Landroid/view/GestureDetector;",
                f"    iget-object v7, p0, L{ACTIVITY};->a1:Landroid/view/ViewGroup;")
    new = _once(new, f"    invoke-virtual {{v5, p1}}, Landroid/view/GestureDetector;->onTouchEvent({EVENT})Z",
                f"    invoke-virtual {{v5, p1, v2, v7}}, {ROUTE}")
    updates[activity] = _once(shell, old, new)
    for name, text in updates.items():
        (root / name).write_text(text, encoding="utf-8")
    return set(updates)
