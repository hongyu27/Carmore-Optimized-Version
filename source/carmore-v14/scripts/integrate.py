"""Deterministic integration against the unmodified 124 disassembly (smali 2.5.2)."""
from pathlib import Path
import re
import shutil

P = 'Lcom/carmore/p1/Manual;'
B = 'Lcom/carmore/p1/Legacy;'
A = 'Ljava/util/concurrent/CountDownLatch;'

def replace(s, before, after):
    if s.count(before) != 1:
        raise ValueError("Expected one anchor: "+before)
    return s.replace(before,after)

def method(s, sig, change):
    start = s.index(sig)
    begin = s.rindex('.method ',0,start+1)
    end = s.index('.end method',start)
    body = s[begin:end]
    patched = change(body)
    if patched == body:
        raise ValueError("No change: "+sig)
    return s[:begin]+patched+s[end:]

def add_start(s, sig, lines):
    def patch(body):
        pos = body.index('\n', body.index('.registers '))
        return body[:pos]+'\n\n    '+lines.replace('\n','\n    ')+body[pos:]
    return method(s,sig,patch)

def guard(s, sig):
    return add_start(s,sig,f"""invoke-static {{}}, {P}->active()Z
move-result v0
if-eqz v0, :p1_stock
return-void
:p1_stock""")

# Retain the original synchronized handoff. An actual vk2 always follows all
# existing 7999 checks. Only a thread-local, one-shot P1 grant may use null.
def handoff(s):
    anchor='    iget-boolean v0, p1, Lvk2;->c:Z'
    assert s.count(anchor)==2
    s=s.replace(anchor,f"""    if-nez p1, :p1_old
    invoke-static {{p2}}, {P}->consume(Ljava/lang/String;)Z
    move-result v0
    if-eqz v0, :cond_6d
    goto :cond_2b
    :p1_old
    invoke-static {{}}, {P}->active()Z
    move-result v0
    if-nez v0, :cond_6d
{anchor}""",1)
    start=s.index(':cond_2b\n    invoke-static' if ':cond_2b\n    invoke-static' in s else '    invoke-static {}, LCarMoreProjectionRecovery;->canAcceptLink()Z')
    s=s[:start]+replace(s[start:],anchor+'\n\n    if-eqz v0, :cond_6d',f"""    if-eqz p1, :p1_peer
{anchor}

    if-eqz v0, :cond_6d
    :p1_peer""")
    anchor='    invoke-static {}, Lcom/carmore/carlife/WirelessExit;->managed()Z'
    s=replace(s,anchor,'    if-eqz p1, :cond_52\n'+anchor)
    anchor='    sput-object p2, Lv00;->q:Ljava/lang/String;'
    return replace(s,anchor,f"""    if-nez p1, :p1_claimed
    invoke-static {{}}, {P}->afterClaim()Z
    move-result v2
    if-eqz v2, :cond_6d
    :p1_claimed
{anchor}""")

def integrate(root,base):
    names=set()
    def file(n): return root/(n+'.smali')
    def patch(n, fn):
        path=file(n)
        before=path.read_text(encoding='utf8')
        after=fn(before)
        if before==after: raise ValueError('not changed '+n)
        path.write_text(after,encoding='utf8',newline='\n')
        names.add(n)
    H='Lcom/carmore/p1/Handoff;'
    def patch_handler(body):
        a='    iget-object v4, v3, Lgi1;->X:Ljava/nio/channels/FileLock;'
        i=body.index(a)
        assert 'check-cast v3, Lgi1;' in body[i-140:i]
        body=body[:i]+f"""    invoke-static {{v3, v1, v2}}, {H}->defer(Landroid/content/Context;Landroid/os/Handler;Landroid/os/Message;)Z
    move-result v4
    if-nez v4, :goto_f6
"""+body[i:]
        a='    if-ne v3, v5, :cond_f6'
        body=replace(body,a,a+'\n    invoke-static {v1}, '+H+'->cancel(Landroid/os/Handler;)V')
        # Handler's ConnectServiceProxy branch. Do not post any new wire message.
        a='    const-string v4, "write error: connectSocket is null"'
        body=replace(body,a,'    invoke-static {v2}, '+P+'->versionMissing(Landroid/os/Message;)V\n'+a)
        a='    move-result v3\n\n    .line 347\n    :goto_15a'
        return replace(body,a,a.replace('    move-result v3','    move-result v3\n    invoke-static {v2, v3}, '+P+'->versionWrite(Landroid/os/Message;I)V'))
    patch('w9',lambda s:method(s,' handleMessage(Landroid/os/Message;)V',patch_handler))
    patch('com/unifiedconnect/app/AndroidRuntimeService',lambda s:add_start(s,' e(Lfi1;)V',
        'invoke-static {p0}, '+H+'->stopping(Landroid/content/Context;)V'))
    a='    invoke-virtual {v4}, Ljava/util/concurrent/atomic/AtomicBoolean;->get()Z'
    patch('hp',lambda s:replace(s,a,'    invoke-static {v5, v4}, '+P+
        '->awaitRadioCleanup(Landroid/content/Context;Ljava/util/concurrent/atomic/AtomicBoolean;)V\n'+a))
    def gate_shell(s):
        def apple(body):
            a='    const-string v2, "com.carmore.app.EngineHostActivity"'
            return replace(body,a,f"""    invoke-static {{p0}}, {H}->allowApple(Landroid/content/Context;)Z
    move-result v2
    if-nez v2, :p1_free
    return-void
    :p1_free
{a}""")
        # Check before setting the shell's in-projection flag or hiding the picker.
        s=add_start(s,' h()V',f'''iget-object v0, p0, Lcom/unifiedconnect/app/UnifiedMainActivity;->c:Ljava/lang/String;
invoke-static {{p0, v0}}, {H}->allowMode(Landroid/content/Context;Ljava/lang/String;)Z
move-result v0
if-nez v0, :p1_allow_mode
return-void
:p1_allow_mode''')
        s=method(s,' l(ZLjava/lang/String;)V',apple)
        # A hot launcher intent can see a Messenger while the engine is still
        # starting. Reuse the existing wait-for-ready branch instead of opening early.
        a='    iget-object v1, p0, Lcom/unifiedconnect/app/UnifiedMainActivity;->X:Landroid/os/Messenger;'
        return method(s,' onNewIntent(Landroid/content/Intent;)V',lambda body:replace(body,a,
            '    iget-boolean v1, p0, Lcom/unifiedconnect/app/UnifiedMainActivity;->Z:Z\n    if-nez v1, :cond_7c\n'+a))
    patch('com/unifiedconnect/app/UnifiedMainActivity',gate_shell)
    def patch_v(s):
        s=method(s,' beginWifiProjection(Lvk2;',handoff)
        # Bind the main attempt ID before any dial worker is started.
        anchor='    invoke-direct {p0, v9}, Lv00;->cmPublishAttempt('+A+')V'
        s=replace(s,anchor,anchor+'\n    invoke-static {v9}, '+P+'->published('+A+')V')
        s=add_start(s,' k(I)V',f'invoke-static {{}}, {P}->switched()V')
        return s+"""
.method public final p1Prepare()Z
    .locals 3
    monitor-enter p0
    :try_start_p1
    invoke-static {}, Lcom/carmore/p1/Legacy;->idle()Z
    move-result v0
    if-eqz v0, :refused
    const/4 v1, 0x1
    invoke-static {v1}, LCarMoreProjectionRecovery;->deferModeSwitch(I)Z
    move-result v0
    if-nez v0, :refused
    invoke-static {}, Lcom/carmore/carlife/WirelessExit;->switchAway()V
    invoke-static {}, Lwk2;->c()Lwk2;
    move-result-object v0
    invoke-virtual {v0}, Lwk2;->j()V
    invoke-static {}, Ln;->a()Ln;
    move-result-object v0
    invoke-virtual {v0}, Ln;->e()V
    invoke-virtual {v0}, Ln;->h()V
    const/4 v2, 0x0
    sput-object v2, Lv00;->q:Ljava/lang/String;
    const/4 v0, 0x5
    invoke-static {v0}, Lv00;->b(I)V
    goto :return_p1
    :refused
    const/4 v1, 0x0
    :return_p1
    monitor-exit p0
    :try_end_p1
    .catchall {:try_start_p1 .. :try_end_p1} :error_p1
    return v1
    :error_p1
    move-exception v0
    monitor-exit p0
    throw v0
.end method
"""
    patch('v00',patch_v)
    # Extend just the connection mode dialog. Other uses of g32 and the
    # shared option list, including its Cancel button, remain untouched.
    def choices(s):
        a='    invoke-static {v0}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;'
        start=s.index('    :cond_b6\n    invoke-static {}, Lac1;->K()I')
        end=s.index('    const-string v12,',start)
        return s[:start]+replace(s[start:end],a,f"""    invoke-static {{v3, v4, v0}}, {P}->options(Ljava/util/ArrayList;Ljava/util/ArrayList;I)I
    move-result v0
{a}""")+s[end:]
    patch('z32',choices)
    def pick(s):
        a='    invoke-static {p1}, Lac1;->O(I)V'
        s=replace(s,a,f"""    invoke-static {{p1}}, {P}->select(I)Z
    move-result v4
    if-nez v4, :cond_31
{a}""")
        a='    invoke-virtual {v3}, Ll42;->f0()V'
        return replace(s,a,a+'\n    if-nez v4, :goto_47')
    patch('g32',pick)
    def summary(body):
        a='    invoke-static {}, Lac1;->K()I'
        return replace(body,a,f"""    invoke-static {{v0}}, {P}->summary(Landroid/widget/TextView;)Z
    move-result v0
    if-eqz v0, :p1_original_label
    return-void
    :p1_original_label
{a}""")
    # Empty by default. Keep every explicit picker and manual-input write.
    patch('o51',lambda s:method(s,' Z()Ljava/lang/String;',lambda body:
        replace(body,'    const-string v2, "XM13"','    const-string v2, ""')))
    def connection_settings(s):
        s=method(s,' d0()V',summary)
        placeholder='未设置（点击手动输入，例如 XM13）'.encode('unicode_escape').decode('ascii')
        s=method(s,' b0()V',lambda body:
            replace(body,'    const-string v1, "'+placeholder+'"','    const-string v1, ""'))
        # Insert before the native card pass, so it also applies row insets and dividers.
        t='    iget-object v3, v1, Ll42;->t2:[Landroid/view/View;'
        s=method(s,' w0(I)V',lambda body: replace(body,t,t+'\n    invoke-static {v3}, '+P+'->refreshSettings([Landroid/view/View;)V'))
        # The release wraps each panel once and reuses it on navigation / night mode.
        anchor = '    :goto_1de\n    const/4 v0, 0x0'
        hook = '    invoke-static {v3, v2}, Lcom/carmore/p1/Settings139;->align([Landroid/view/View;I)V'
        s=method(s,' w0(I)V',lambda body: replace(body,anchor,'    :goto_1de\n'+hook+'\n    const/4 v0, 0x0'))
        a='    invoke-static {v0}, LCarMoreLowMemory;->bindAndroidRenderNote(Landroid/view/View;)V'
        return replace(s,a,'    invoke-static {v0}, '+P+'->settings(Landroid/view/View;)V\n'+a)
    patch('l42',connection_settings)
    def page_mode(body):
        # Only use the old 2 for its day/night artwork, after legacy
        # coercion. Never persist or start it. J(false) stays explicit.
        a='    :cond_5\n    const/4 v2, 0x1'
        body=replace(body,a,f"""    :cond_5
    if-eqz p2, :p1_menu_ready
    invoke-static {{}}, {P}->preferred()Z
    move-result v2
    if-eqz v2, :p1_menu_ready
    const/4 p1, 0x2
    :p1_menu_ready
    const/4 v2, 0x1""")
        a='    invoke-static {p1}, Lac1;->O(I)V'
        body=replace(body,a,'    if-nez v4, :p1_visual\n'+a+'\n    :p1_visual')
        a='    invoke-static {v5, p1}, Lcom/carmore/carlife/WirelessPrompt;->bind(Landroid/view/View;I)Z\n\n    move-result v5'
        return replace(body,a,f"""    move-object v6, v5
{a}
    if-eqz v4, :p1_old_connect
    invoke-static {{v6}}, {P}->waiting(Landroid/view/View;)V
    return-void
    :p1_old_connect""")
    def service(body):
        # Keep service creation, handler state, and explicit USB events.
        # Don't start the previous passive transport on a direct cold start.
        a='    invoke-virtual {v0}, Lv00;->f()V'
        return replace(body,a,f"""    invoke-static {{p0}}, {P}->preferred(Landroid/content/Context;)Z
    move-result v1
    if-nez v1, :p1_wait
{a}
    :p1_wait""")
    patch('com/baidu/carlifevehicle/connect/ConnectService',lambda s:method(s,' a()V',service))
    def patch_ac(s):
        from retire131 import retire
        s=retire(s)
        s=method(s,' J(IZ)V',page_mode)
        s=add_start(s,' onClick(Landroid/view/View;)V',f"""invoke-static {{p1}}, {P}->dock(Landroid/view/View;)Z
move-result v0
if-eqz v0, :p1_original_click
return-void
:p1_original_click""")
        a='    invoke-static {p1}, Lcom/carmore/carlife/ConnectLayout;->page(Landroid/view/View;)V'
        s=replace(s,a,a+'\n    invoke-static {p1}, '+P+'->install(Landroid/view/View;)V')
        return add_start(s, ' J(IZ)V',f"""if-eqz p2, :p1_restore
invoke-static {{}}, {P}->active()Z
move-result v0
if-eqz v0, :p1_restore
return-void
:p1_restore""")
    patch('ac1',patch_ac)
    patch('CarMoreAndroidHotspot',lambda s:guard(s,' request(Z)V')+"""
.method public static p1Busy()Z
    .locals 2
    const-class v0, LCarMoreAndroidHotspot;
    monitor-enter v0
    :try_start_p1
    sget-object v1, LCarMoreAndroidHotspot;->worker:LCarMoreAndroidHotspot;
    monitor-exit v0
    :try_end_p1
    .catchall {:try_start_p1 .. :try_end_p1} :error_p1
    if-eqz v1, :free
    const/4 v0, 0x1
    return v0
    :free
    const/4 v0, 0x0
    return v0
    :error_p1
    move-exception v1
    monitor-exit v0
    throw v1
.end method
""")
    patch('wk2',lambda s:guard(s,' carMoreArmListener(Z)V'))
    def patch_rec(s):
        # A previous hotspot choice can leave WirelessExit held even after
        # the P1 session has stopped. Only re-arm on an explicit switch back.
        s=add_start(s,' cmListenWireless()V',f"""invoke-static {{}}, {P}->preferred()Z
move-result v0
if-eqz v0, :p1_legacy_listen
return-void
:p1_legacy_listen""")
        s=guard(s,' hotspotState(I)V')
        s=guard(s,' rearm(III)V')
        s=add_start(s,' willDisconnect(Z)V',f'if-eqz p0, :p1_no_loss\ninvoke-static {{}}, {P}->lost()V\n:p1_no_loss')
        s=add_start(s,' cancel()V',f'invoke-static {{}}, {P}->switched()V')
        a='    invoke-static {v1}, Lcom/carmore/carlife/UsbExit;->wirelessReady(Landroid/content/Context;)V'
        return replace(s,a,a+'\n    invoke-static {p0}, '+P+'->video('+A+')V')
    patch('CarMoreProjectionRecovery',patch_rec)
    def patch_cleanup(s):
        # Carry this decision with the exact Cleanup object. An explicit switch or
        # a paused wireless connection retains priority over passive restoration.
        owner='LCarMoreProjectionRecovery$Cleanup;'
        s=replace(s,'# instance fields','# instance fields\n.field private final p1Direct:Z')
        a='    iput-wide p4, p0, '+owner+'->retry:J'
        s=replace(s,a,a+f"""
    invoke-static {{p2}}, {P}->takeCleanup(I)Z
    move-result p1
    iput-boolean p1, p0, {owner}->p1Direct:Z""")
        a='    :cond_44\n    invoke-static {}, Lcom/carmore/carlife/UsbCycle;->held()Z'
        return replace(s,a,f"""    :cond_44
    iget-boolean v0, p0, {owner}->p1Direct:Z
    if-eqz v0, :p1_old_rearm
    const/4 v0, 0x0
    invoke-static {{v0}}, {P}->resumeListener(Z)V
    return-void
    :p1_old_rearm
    invoke-static {{}}, Lcom/carmore/carlife/UsbCycle;->held()Z""")
    patch('CarMoreProjectionRecovery$Cleanup',patch_cleanup)
    patch('com/baidu/carlifevehicle/CarlifeActivity',lambda s:add_start(s,' onDestroy()V',f'invoke-static {{p0}}, {P}->destroyed(Landroid/app/Activity;)V'))
    a='    invoke-virtual {v1, v0}, Lr00;->d(Landroid/os/Message;)Z'
    patch('xv',lambda s:method(s,' c()V',lambda b:replace(b,a,a+'\n    move-result v1\n    invoke-static {v1}, '+P+'->versionDispatch(Z)V')))
    def bind(s,sock,dest,token,port,result):
        index=s.index('Ljava/net/Socket;->connect(Ljava/net/SocketAddress;I)V')
        i=s.rindex('    invoke-virtual {',0,index)
        assert s[i:index].startswith('    invoke-virtual {'+sock+', '+dest+',')
        end=s.index('\n',index)
        before='    invoke-static {'+', '.join([sock,dest,token])+'}, '+P+'->bind(Ljava/net/Socket;Ljava/net/SocketAddress;'+A+')V\n'
        s=s[:i]+before+s[i:]
        pos=s.index('->installProjectionSocket(')
        j=s.index('    move-result '+result+'\n',pos)
        j=s.index('\n',j)
        hook='\n    invoke-static {'+', '.join([port,token,result])+'}, '+P+'->registered(I'+A+'Z)V'
        return s[:j]+hook+s[j:]
    def socket_worker(b):
        b=bind(b,'v5','v6','v2','v8','v4')
        a='    invoke-static {v2, v3, v4}, Lcom/carmore/carlife/WirelessExit;->channelException('+A+'Ljava/lang/String;Ljava/lang/Exception;)V'
        return replace(b,a,a+'\n    invoke-static {v2, v3, v4, v5}, '+P+'->channelError('+A+'Ljava/lang/String;Ljava/lang/Exception;Ljava/net/Socket;)V')
    patch('s00',lambda s:method(s,' run()V',socket_worker))
    patch('qb2',lambda s:method(s,' k(Lwk2;',lambda b:bind(b,'v4','v2','v7','v6','v2')))
    a='    invoke-interface {v0}, Lcom/carmore/carlife/FirstFrame$Target;->carLifePresent()V'
    patch('com/carmore/carlife/FirstFrame',lambda s:replace(s,a,a+'\n    invoke-static {}, '+P+'->frame()V'))
    # Keep file rotation and snapshot reads on the original serial queue.
    patch('CarMoreDiagnostics',lambda s:s+"""
.method public static p1ReadLogs(Ljava/lang/Runnable;)V
    .locals 1
    sget-object v0, LCarMoreDiagnostics;->io:Ljava/util/concurrent/ScheduledExecutorService;
    invoke-interface {v0, p0}, Ljava/util/concurrent/ScheduledExecutorService;->execute(Ljava/lang/Runnable;)V
    return-void
.end method
""")
    out=file('com/carmore/p1/Legacy')
    out.parent.mkdir(exist_ok=True,parents=True)
    if out.exists():raise ValueError('duplicate bridge')
    shutil.copyfile(base/'bridge/Legacy.smali',out)
    import ui131,stage131
    stage131.apply(root)
    names.update(ui131.apply(root))
    import hotspot140
    names.update(hotspot140.apply(root))
    import hotspot141,start141
    names.update(hotspot141.apply(root))
    names.update(start141.apply(root))
    import known142
    names.update(known142.apply(root))
    # Use the mainline identity and version on all visible surfaces.
    from variant import VERSION_NAME, VERSION_CODE
    display = f'{VERSION_NAME} ({VERSION_CODE})'
    patch('com/unifiedconnect/app/AboutActivity', lambda s:
          replace(s, '"1.3 (124)"', '"' + display[1:] + '"'))
    patch('CarMoreDiagnostics', lambda s:
          replace(s, 'CarMore V1.3 (124) Android connection log',
                  'CarMore ' + display + ' Android connection log'))
    # Settings previously added a second V in front of PackageInfo.versionName.
    anchor = ('    const-string v2, "V"\n\n    .line 130\n'
              '    invoke-static {v2, v0}, Lbk0;->l(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;')
    patch('l42', lambda s: replace(s, anchor, anchor.replace('"V"', '""')))
    return sorted(names)
