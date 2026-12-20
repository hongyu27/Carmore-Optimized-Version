"""U004-2. Adjust existing CarLife settings only after original views and actions bind."""
from usb118 import once


def patch(root):
    path = root / 'l42.smali'
    text = path.read_text(encoding='utf-8')
    owner = 'Lcom/carmore/carlife/SettingsLayout;'
    # SaveMenu and the U002 Bluetooth row have already been inserted. Keep the
    # Help page's title and the original selection / diagnostic callbacks intact.
    anchor = """    invoke-virtual {v1, v6}, Ll42;->w0(I)V

    .line 306
    iget-object v0, v1, Llg;->o1:Landroid/view/View;"""
    text = once(text, anchor, anchor + f'\n    invoke-static {{v0}}, {owner}->bind(Landroid/view/View;)V')
    # These rows are inflated lazily and replaced by the stock refresh routines.
    for reg, line, first in [('v4', 47, 'v5, 0x7f0a01d8'), ('v9', 157, 'v10, 0x7f0a025e')]:
        anchor = f'    move-result-object {reg}\n\n    .line {line}\n    const {first}'
        text = once(text, anchor, anchor.replace('\n\n', f'\n    invoke-static {{{reg}}}, {owner}->deviceRow(Landroid/view/View;)V\n\n'))
    anchor = """    :cond_12a
    :goto_12a
    return-void"""
    text = once(text, anchor, anchor.replace('    return-void', f"""    iget-object v0, p0, Ll42;->s1:Landroid/widget/LinearLayout;
    invoke-static {{v0}}, {owner}->keys(Landroid/widget/LinearLayout;)V
    return-void"""))
    path.write_text(text, encoding='utf-8')
    return {path.name}
