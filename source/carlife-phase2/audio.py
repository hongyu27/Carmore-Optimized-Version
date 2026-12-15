"""116 dual music tracks only. Leave the single-track, speech and telephony paths alone."""
from hashlib import sha256

ORIGINAL = {
    'zc.smali': '721105e1c3c08bebb2c465c43410991f06178c29c85220e7e28e7c6f07753613',
    'dd.smali': '0b8826cfc55156124119a9245297f3df6906e39b27878d3a314740c3eed5d865',
    'cd.smali': '89ff8cd5ee6f969576a8368cacb0f7b72975c83d6651c0dd54c2147127f97c7c',
    'ed.smali': '7b7ddb6a0eacf3453d119f1169075de5626c7eb309a5d171727d6384efb48080',
}
DUCKING = 'Lcom/carmore/carlife/Ducking;'
MUSIC = 'Landroid/media/AudioTrack;'
OWNER = 'Ljava/lang/Object;'


def _replace(text, old, new, count=1):
    if text.count(old) != count:
        raise ValueError(f'Expected {count} matches for {old!r}')
    return text.replace(old, new)


def _focus(text, manager, obj, start, end, skip):
    # Both 116 listeners reserve v10 for the log message, which is already consumed.
    # v0 and v1 are dead in the final duck arm. Keep the old branch exit (incl. event 3005).
    begin = f'    :{start}\n'
    finish = f'    :{end}\n'
    if text.count(begin) != 1 or text.count(finish) != 1:
        raise ValueError('Unexpected CarLife music focus branch')
    old = text[text.index(begin):text.index(finish)]
    track = f'    iget-object p1, {obj}, L{manager};->a:{MUSIC}'
    if not old.startswith(begin + track + '\n'):
        raise ValueError('Not a media track')
    # Read the same CarLife setting as n32, including its default. A corrupt preference
    # must not take down a focus callback; fall back to no volume reduction.
    new = f"""{begin}{track}
    const/4 v1, 0x0
    :try_start_duck
    invoke-static {{}}, Log2;->a()Log2;
    invoke-static {{}}, Liq1;->r()Liq1;
    move-result-object v0
    const-string v10, "MEDIA_TTS_SET"
    invoke-virtual {{v0, v1, v10}}, Liq1;->s(ILjava/lang/String;)I
    move-result v1
    :try_end_duck
    .catch Ljava/lang/RuntimeException; {{:try_start_duck .. :try_end_duck}} :duck_default
    goto :duck_apply
    :duck_default
    move-exception v0
    const/4 v1, 0x0
    :duck_apply
    invoke-static {{{obj}, p1, v1}}, {DUCKING}->duck({OWNER}{MUSIC}I)V

"""
    text = _replace(text, old, new)
    # Unrelated gains retain the original volume, user pause and call handling.
    # A matched prompt only restores gain. In particular, don't send MUSIC_STATUS
    # to the phone. Keep the stock log and focus reporting after that block.
    return_gate = ''
    if manager == 'ed':
        # ed.f sets C only after the phone has actually been told to pause.
        # Even if a fresh request intervened, leave ed.n(1) and its C clear to 116.
        return_gate = f"""    iget-boolean v10, v4, Led;->C:Z
    if-eqz v10, :check_prompt
    invoke-static {{v4}}, {DUCKING}->release({OWNER})V
    goto :original_gain
    :check_prompt
"""
    return_gate += f"""    invoke-static {{{obj}, p1}}, {DUCKING}->gain({OWNER}{MUSIC})Z
    move-result v10
    if-eqz v10, :original_gain
"""
    return_gate += f'    goto :{skip}\n    :original_gain\n'
    marker = f"    invoke-virtual {{{obj}, {'v6' if manager == 'cd' else 'v5'}}}, L{manager};->{'l' if manager == 'cd' else 'o'}(Z)V"
    if text.count(marker) != 1:
        raise ValueError('Unexpected CarLife music gain branch')
    head, tail = text.split(marker)
    which, rest = tail.split(begin)
    which = _replace(which, track + '\n', track + '\n' + return_gate)
    loss = '    invoke-virtual {v7, v0}, Landroid/media/AudioManager;->unregisterMediaButtonEventReceiver(Landroid/content/ComponentName;)V'
    which = _replace(which, loss, f'    invoke-static {{{obj}}}, {DUCKING}->loss({OWNER})V\n' + loss, 2)
    return head + marker + which + begin + rest


def _manager(text, manager, stop):
    # The other stop in each class belongs to TTS. Do not touch it.
    marker = f'    :try_start_{stop}\n    invoke-virtual {{p1}}, {MUSIC}->stop()V'
    text = _replace(text, marker, f'    invoke-static {{p0}}, {DUCKING}->release({OWNER})V\n' + marker)
    acquired = '    invoke-virtual {v0, v1}, Landroid/media/AudioManager;->registerMediaButtonEventReceiver(Landroid/content/ComponentName;)V'
    text = _replace(text, acquired, acquired + f"""
    iget-object v1, p0, L{manager};->a:{MUSIC}
    invoke-static {{p0, v1}}, {DUCKING}->acquired({OWNER}{MUSIC})V""")
    # Focus refusal is a real pause, not the end of a spoken prompt.
    failure = ('    :cond_1a\n    invoke-static {v2}, Lcd;->k(I)V' if manager == 'cd'
               else '    :cond_52\n    invoke-static {}, Led;->l()V')
    return _replace(text, failure, failure.replace('\n', f'\n    invoke-static {{p0}}, {DUCKING}->loss({OWNER})V\n'))


def patch(root):
    files = {}
    for path, expected in ORIGINAL.items():
        data = (root / path).read_bytes()
        if sha256(data).hexdigest() != expected:
            raise ValueError(f'Expected 116 audio class {path} from baksmali 2.5.2')
        files[path] = data.decode('utf-8')
    files['zc.smali'] = _focus(files['zc.smali'], 'cd', 'v5', 'cond_cf', 'cond_dd', 'cond_a3')
    files['dd.smali'] = _focus(files['dd.smali'], 'ed', 'v4', 'cond_f9', 'goto_11d', 'cond_c4')
    files['cd.smali'] = _manager(files['cd.smali'], 'cd', '5f')
    files['ed.smali'] = _manager(files['ed.smali'], 'ed', '79')
    for path, text in files.items():
        (root / path).write_bytes(text.encode('utf-8'))
    return set(files)
