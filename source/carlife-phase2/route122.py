"""F7. Observe the declared transfer mode, chosen player and track metadata only."""
from hashlib import sha256
from phone119 import once


# cd and ed are already pinned and patched by audio.py. Only change their music methods.
ORIGINAL = {
    'em0': '731021e54eb1bef42c0f6a7d3a43d30e58c6be129a961c42d15c4bacd4b0dc16',
    'gn1': '9a0f4f7c4be0caf28f8201ad8c747bfa0ab0006d07ca390d6b056c253c613339',
    'fd': 'e0e55d99e4fa50052fa5f3f962b1029a6860109d3d90ec2b4e76d1b1c268b142',
}


def capability(text):
    # em0.a runs when constructing the phone capability list. Copy only this
    # scalar, not the list, and invalidate the previous value on reconstruction.
    field = '.field public static d:Lem0;'
    text = once(text, field, field + '\n.field public static volatile cmTransfer:I = -0x1')
    clear = '    invoke-virtual {v0}, Ljava/util/ArrayList;->clear()V'
    text = once(text, clear, clear + """
    const/4 v1, -0x1
    sput v1, Lem0;->cmTransfer:I""")
    key = '    const-string v2, "AUDIO_TRANSMISSION_MODE"'
    prefix, rest = text.split(key)
    value = '    move-result v3'
    before, tail = rest.split(value, 1)
    if 'Lov;->E(Ljava/lang/String;)I' not in before:
        raise ValueError('Unexpected capability getter')
    return prefix + key + before + value + '\n    sput v3, Lem0;->cmTransfer:I' + tail


def player(text):
    # v2 is the flag already used to select both o8/q8 and d/g. Capture the
    # current setting once per player, independently of the stored capability.
    anchor = '    invoke-static {v5, v0}, Lta1;->b(Ljava/lang/String;Ljava/lang/String;)V'
    text = once(text, anchor, anchor + '\n    invoke-static {v2}, Lgn1;->cmAudioPlayer(Z)V')
    return text + """
.method private static cmAudioPlayer(Z)V
    .locals 2
    :read
    const-string v0, "AUDIO_TRANSMISSION_MODE"
    invoke-static {v0}, Lov;->E(Ljava/lang/String;)I
    move-result v0
    :read_end
    .catch Ljava/lang/RuntimeException; {:read .. :read_end} :unknown
    .catch Ljava/lang/LinkageError; {:read .. :read_end} :unknown
    goto :report
    :unknown
    move-exception v0
    const/4 v0, -0x1
    :report
    sget v1, Lem0;->cmTransfer:I
    invoke-static {p0, v0, v1}, Lcom/carmore/carlife/AudioRouteLog;->player(ZII)Ljava/lang/String;
    move-result-object v0
    invoke-static {v0}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    :reported
    .catch Ljava/lang/RuntimeException; {:report .. :reported} :failed
    .catch Ljava/lang/LinkageError; {:report .. :reported} :failed
    return-void
    :failed
    move-exception v0
    return-void
.end method

.method public static cmTrack(Landroid/media/AudioTrack;I)V
    .locals 1
    :start
    invoke-static {p0, p1}, Lcom/carmore/carlife/AudioRouteLog;->route(Landroid/media/AudioTrack;I)Ljava/lang/String;
    move-result-object v0
    if-eqz v0, :end
    invoke-static {v0}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
    :end
    .catch Ljava/lang/RuntimeException; {:start .. :end} :failed
    .catch Ljava/lang/LinkageError; {:start .. :end} :failed
    return-void
    :failed
    move-exception v0
    return-void
.end method
"""


def shared(text):
    # fd.a retains p4 throughout creation and reuse. On this player both TTS
    # and voice carry role 2; never claim that this role distinguishes them.
    anchor = '    invoke-virtual {p1}, Landroid/media/AudioTrack;->play()V'
    return once(text, anchor, anchor + """
    const/4 v0, 0x2
    if-gt p4, v0, :cond_105
    invoke-static {p1, p4}, Lgn1;->cmTrack(Landroid/media/AudioTrack;I)V""")


def music(text, name):
    for signature in ['f()V', 'h(III)V']:
        start = text.index('.method public final '+signature+'\n')
        end = text.index('.end method', start)
        block = text[start:end]
        # v0 and v1 are dead at the shared exit, including reinitialisation.
        block = once(block, '    return-void', f"""    iget-object v0, p0, L{name};->a:Landroid/media/AudioTrack;
    const/4 v1, 0x3
    invoke-static {{v0, v1}}, Lgn1;->cmTrack(Landroid/media/AudioTrack;I)V
    return-void""")
        text = text[:start] + block + text[end:]
    return text


def patch(root):
    for name, digest in ORIGINAL.items():
        if sha256((root/(name+'.smali')).read_bytes()).hexdigest() != digest:
            raise ValueError('Unexpected 116 audio source: ' + name)
    edits = {'em0': capability, 'gn1': player, 'fd': shared,
             'cd': lambda text: music(text, 'cd'), 'ed': lambda text: music(text, 'ed')}
    files = {n+'.smali': edit((root/(n+'.smali')).read_text()) for n, edit in edits.items()}
    for name, text in files.items():
        (root/name).write_text(text)
    return set(files)
