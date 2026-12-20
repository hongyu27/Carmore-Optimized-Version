"""U004: keep the host's original content, listeners, accessibility and theme."""
from pathlib import Path

from usb118 import once

HOME = 'com/unifiedconnect/app/UnifiedMainActivity.smali'
ADAPTIVE = 'Lcom/carmore/carlife/HomeLayout;'


def patch(root: Path) -> set:
    path = root / HOME
    text = path.read_text(encoding='utf-8')
    for prefix in ('new-instance v8, ', 'invoke-direct {v8, v1}, '):
        text = once(text, prefix + 'Landroid/widget/ScrollView;', prefix + ADAPTIVE)
    path.write_text(text, encoding='utf-8')
    return {HOME}
