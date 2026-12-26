"""Targeted 124 launcher and CarLife exit-dialog hooks. No new registers or labels."""
from pathlib import Path

UI = 'Lcom/carmore/p1/Ui131;->'


def replace(text, old, new):
    if text.count(old) != 1:
        raise ValueError('Unexpected UI 131 anchor: ' + old)
    return text.replace(old, new)


def apply(base):
    base = Path(base)
    home = base/'com/unifiedconnect/app/UnifiedMainActivity.smali'
    layout = base/'com/carmore/carlife/HomeLayout.smali'
    life = base/'com/baidu/carlifevehicle/CarlifeActivity.smali'
    h, l, c = [f.read_text(encoding='utf-8') for f in (home, layout, life)]
    h = replace(h,
        'invoke-virtual {v0, v8, v2}, Landroid/view/ViewGroup;->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V',
        'invoke-static {v0, v8, v2}, '+UI+'attach(Landroid/view/ViewGroup;Landroid/widget/ScrollView;Landroid/view/ViewGroup$LayoutParams;)V')
    h = replace(h, 'invoke-virtual {v3, v0}, Landroid/view/View;->setVisibility(I)V',
                'invoke-static {v3, v0}, '+UI+'visible(Landroid/view/View;I)V')
    color = 'invoke-virtual {v3, v0}, Landroid/view/View;->setBackgroundColor(I)V'
    start = h.index('iget-object v3, p0, Lcom/unifiedconnect/app/UnifiedMainActivity;->P0:Landroid/widget/LinearLayout;')
    end = h.index('iget-object v3, p0, Lcom/unifiedconnect/app/UnifiedMainActivity;->V0:Landroid/widget/TextView;', start)
    h = h[:start] + replace(h[start:end], color, 'invoke-static {v3, v0}, '+UI+'background(Landroid/view/View;I)V') + h[end:]
    # Both accesses to body[4], the shape guard and the sizing pass.
    for reg in ('v13', 'v3'):
        regs = '{v9, '+reg+'}, '
        l = replace(l, 'invoke-virtual '+regs+'Landroid/widget/LinearLayout;->getChildAt(I)Landroid/view/View;',
                    'invoke-static '+regs+UI+'action(Landroid/widget/LinearLayout;I)Landroid/view/View;')
    start = c.index('.method public final I()V')
    end = c.index('.end method', start)
    show = 'invoke-virtual {v0}, Landroid/app/Dialog;->show()V'
    c = c[:start] + replace(c[start:end], show, 'invoke-static {v0}, '+UI+'exit(Landroid/app/Dialog;)V\n\n    '+show) + c[end:]
    for f, text in ((home, h), (layout, l), (life, c)):
        f.write_text(text, encoding='utf-8', newline='\n')
    return {f.relative_to(base).with_suffix('').as_posix() for f in (home, layout, life)}
