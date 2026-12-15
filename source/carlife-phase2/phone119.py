"""Expose phone replies separately from the local CarLife channel lifecycle."""
from pathlib import Path


EVENT = 'LCarMoreDiagnostics;->event(Ljava/lang/String;)V'


def once(text, old, new):
    if text.count(old) != 1:
        raise ValueError(f"Expected one 116 diagnostic anchor: {old[:80]}")
    return text.replace(old, new, 1)


def diagnostics(text):
    # Snapshots also contain events from older runs. Tag the run, not just the file.
    text = once(text, '"engine started sdk="', '"engine started version=123 sdk="')
    text = once(text, '"session connected mode="', '"local channels ready mode="')
    return once(text, 'Columns: epochMs, uptimeMs, event',
                'Columns: epochMs, elapsedRealtimeMs, event')


def replies(text):
    # The existing version log is built from a literal and getMatchStatus()I.
    # Log the actual integer before the original adaptive compatibility branch.
    text = once(text, 'const-string v12, "Protocol Version Match Version: "',
                'const-string v12, "phone protocol matchStatus="')
    anchor = """    .line 1442
    invoke-static {v4, v2}, Lta1;->b(Ljava/lang/String;Ljava/lang/String;)V"""
    text = once(text, anchor, anchor + f'\n    invoke-static {{v2}}, {EVENT}')

    # v2 is overwritten by getToken() and v6 by F(II)Z. Use only fixed markers.
    # Never forward a parsed message, token, device description or video payload.
    parsed = ('    sput-object v0, Lpv;->c:Lcom/baidu/carlife/protobuf/'
              'CarlifeDeviceInfoProto$CarlifeDeviceInfo;')
    text = once(text, parsed, parsed + f"""
    const-string v2, "phone info parsed"
    invoke-static {{v2}}, {EVENT}""")
    size = '    invoke-static {v5, v0}, Lcom/baidu/carlifevehicle/CarlifeActivity;->F(II)Z'
    return once(text, size, f"""    const-string v6, "phone video size reply"
    invoke-static {{v6}}, {EVENT}
""" + size)


def decoder(text):
    # The original C1 helper can notify via the render callback or compatibility path.
    entry = '.method public final carLifePresent()V\n    .locals 1'
    return once(text, entry, entry + f"""
    const-string v0, "decoder ready (callback or fallback)"
    invoke-static {{v0}}, {EVENT}""")


def patch(root: Path) -> set:
    edits = {'CarMoreDiagnostics.smali': diagnostics, 'mv.smali': replies, 'b70.smali': decoder}
    patched = {name: fn((root / name).read_text(encoding='utf-8')) for name, fn in edits.items()}
    for name, text in patched.items():
        (root / name).write_text(text, encoding='utf-8')
    return set(patched)
