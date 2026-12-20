"""U004 on both pinned CarLife connection layouts and the shared title bar."""
from pathlib import Path

from usb118 import once

LAYOUT = 'Lcom/carmore/carlife/ConnectLayout;'


def install(text, name):
    # The original fragment has already installed listeners, labels and colors.
    marker = '.method public final p(Landroid/view/LayoutInflater;'
    start = text.index(marker)
    end = text.index('.end method', start)
    anchor = '    return-object p1'
    new = f'    invoke-static {{p1}}, {LAYOUT}->{name}(Landroid/view/View;)V\n' + anchor
    return text[:start] + once(text[start:end], anchor, new) + text[end:]


def patch(root: Path) -> set:
    for cls, method in (('ac1', 'page'), ('ot0', 'help')):
        file = root / (cls + '.smali')
        file.write_text(install(file.read_text(), method))
    # Theme changes call G again. The title binder is idempotent and does not
    # replace the themed button, the activity overlay or their click listeners.
    file = root / 'lg.smali'
    anchor = '    invoke-static {p1, v1}, Llg;->H(Landroid/view/View;Landroid/content/Context;)V'
    file.write_text(once(file.read_text(), anchor, anchor +
        f'\n    invoke-static {{p1}}, {LAYOUT}->title(Landroid/view/View;)V'))
    return {'ac1.smali', 'lg.smali', 'ot0.smali'}
