"""Keep explicit CarPlay pairing and the OEM protocol implementation. Filter only auto selection."""
from integrate import replace, method

PAIR='Lcom/carmore/p1/Pairing131;->'
CTX='Landroid/content/Context;'
PP='Lcom/carmore/shaded/pp;'
NAME='com/carmore/shaded/pp.smali'
EXPECTED='e7914817d0de99e2b95a1e7e1652b53dd03990352ad2f65b347477adbb279dec'
def patch(s):
    def selection(body):
        anchor='    if-eqz v1, :cond_3f'
        return replace(body,anchor,f'''    iget-object v2, p0, {PP}->S5:{CTX}
    invoke-static {{v2, v0, v1}}, {PAIR}appleChoices({CTX}Ljava/util/Set;Ljava/lang/String;)Ljava/util/Set;
    move-result-object v0

{anchor}''')
    s=method(s,' H6(Landroid/bluetooth/BluetoothAdapter;)',selection)
    # Inside existing exception handling, immediately before taking the socket creation lock.
    def opening(body):
        anchor='    iget-object v2, v1, '+PP+'->U6:Ljava/lang/Object;\n\n    monitor-enter v2\n    :try_end_553'
        assert body.index('    :cond_531\n') < body.index(anchor) < body.index('    :try_start_55b\n')
        return replace(body,anchor,f'''    iget-object v2, v1, {PP}->S5:{CTX}
    invoke-static {{v2, v5}}, {PAIR}beforeApple({CTX}Landroid/bluetooth/BluetoothDevice;)V

{anchor}''')
    s=method(s,' j6(I)V',opening)
    def closing(body):
        anchor='    :cond_36\n    return-void'
        assert 'wireless Bluetooth socket' in body
        return replace(body,anchor,f'''    iget-object v0, p0, {PP}->S5:{CTX}
    invoke-static {{v0}}, {PAIR}appleClosed({CTX})V

{anchor}''')
    return method(s,' E3()V',closing)

PATCHES = {NAME: patch}
