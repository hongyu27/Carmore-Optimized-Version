"""Reuse the CarLife wired card. Apply after usb118, before DEX assembly."""
from pathlib import Path

from usb118 import once


HINT = '没连上？点「有线重连」'


def patch(root: Path) -> set:
    path = root / 'ac1.smali'
    page = path.read_text(encoding='utf-8')

    # J has the existing dock_wired_text in v5 and the wired flag in v3.
    # The original color lookup overwrites v11 before it is next used.
    anchor = '    check-cast v5, Landroid/widget/TextView;\n\n    .line 120'
    page = once(page, anchor, anchor + """
    if-eqz v3, :cm_show_wired
    const-string v11, "有线重连"
    goto :cm_wired_label
    :cm_show_wired
    const-string v11, "有线"
    :cm_wired_label
    invoke-virtual {v5, v11}, Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V""")

    # Both mode selection (J) and AOA idle events (P) write the subtitle.
    # Keep the original integer resource branch for non-USB modes.
    page = once(page, """    const v3, 0x7f12012c

    .line 263
    .line 264
    .line 265
    goto :goto_112""", f"""    const-string v3, "{HINT}"
    invoke-virtual {{v5, v3}}, Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V
    goto :cond_115""")
    page = once(page, """    const v1, 0x7f12012c

    .line 54
    .line 55
    .line 56
    invoke-virtual {v0, v1}, Landroid/widget/TextView;->setText(I)V""", f"""    const-string v1, "{HINT}"
    invoke-virtual {{v0, v1}}, Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V""")

    # Only explicit taps in wired mode share the retry path. J and N also
    # have non-click callers (view creation, settings and timer callbacks).
    anchor = '    if-ne p1, v0, :cond_14'
    page = once(page, anchor, anchor + """
    invoke-static {}, Lac1;->K()I
    move-result v0
    if-eqz v0, :cm_retry_wired""")
    anchor = '    invoke-virtual {p0, v1, v1}, Lac1;->J(IZ)V'
    page = once(page, anchor, """    invoke-static {}, Lac1;->K()I
    move-result v0
    if-nez v0, :cm_select_wired
    :cm_retry_wired
    invoke-static {}, LCarMoreProjectionRecovery;->cmRetryWired()Z
    move-result v0
    if-eqz v0, :cm_select_wired
    return-void
    :cm_select_wired
    const/4 v1, 0x0
""" + anchor)
    path.write_text(page, encoding='utf-8')
    return {path.name}
