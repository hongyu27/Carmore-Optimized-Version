"""B7 audio status and U002 settings consolidation for the pinned 116 layout."""
import json


def _once(s, old, new):
    n = s.count(old)
    if n != 1:
        raise ValueError(f'Expected one 116 settings anchor, found {n}: {old[:60]}')
    return s.replace(old, new, 1)


def _label(s, register, old, new):
    prefix = f'    const-string {register}, '
    return _once(s, prefix + json.dumps(old), prefix + json.dumps(new))


# Mirror xc.a's requested STREAM / USAGE number. A custom 0 is valid.
# These methods live in the existing settings class so they need no reflective access.
_READERS = r"""
.method private static cmRoutePort(I)Lcom/carmore/carlife/RouteStatus$Port;
    .locals 4
    invoke-static {p0}, Ltf2;->C(I)Z
    move-result v0
    invoke-static {p0}, Ltf2;->x(I)I
    move-result v1
    if-gez v1, :ready
    invoke-static {p0}, Ltf2;->w(I)I
    move-result v2
    if-eqz v0, :usage
    invoke-static {v2}, Lh62;->e(I)I
    move-result v1
    if-ltz v1, :fallback
    const/16 v3, 0xf
    if-lt v1, v3, :ready
    :fallback
    const/4 v1, 0x3
    goto :ready
    :usage
    invoke-static {v2}, Lh62;->f(I)I
    move-result v1
    :ready
    new-instance v3, Lcom/carmore/carlife/RouteStatus$Port;
    invoke-direct {v3, v0, v1}, Lcom/carmore/carlife/RouteStatus$Port;-><init>(ZI)V
    return-object v3
.end method

.method public final cmRefreshAudio()V
    .locals 0
    invoke-virtual {p0}, Ll42;->Y()V
    return-void
.end method

.method public static cmRouteSummary(I)Ljava/lang/String;
    .locals 1
    invoke-static {}, Ll42;->cmRouteSnapshot()Lcom/carmore/carlife/RouteStatus;
    move-result-object v0
    if-eqz v0, :unavailable
    invoke-virtual {v0, p0}, Lcom/carmore/carlife/RouteStatus;->format(I)Ljava/lang/String;
    move-result-object v0
    return-object v0
    :unavailable
    const-string v0, "当前音轨未确认"
    return-object v0
.end method

.method private static cmRouteSnapshot()Lcom/carmore/carlife/RouteStatus;
    .locals 11
    :snapshot_start
    const/4 v1, -0x1
    invoke-static {}, Lov;->C()Lov;
    const-string v2, "AUDIO_TRACK_NUM"
    invoke-static {v2}, Lov;->E(Ljava/lang/String;)I
    move-result v2
    const/4 v3, -0x1
    const-string v4, "AUDIO_TRACK_STREAM_TYPE"
    invoke-static {v4}, Lov;->E(Ljava/lang/String;)I
    move-result v4
    const/4 v5, 0x0
    invoke-static {v5}, Ll42;->cmRoutePort(I)Lcom/carmore/carlife/RouteStatus$Port;
    move-result-object v5
    const/4 v6, 0x1
    invoke-static {v6}, Ll42;->cmRoutePort(I)Lcom/carmore/carlife/RouteStatus$Port;
    move-result-object v6
    const/4 v7, 0x0
    const/4 v8, 0x0

    # gn1 and the managers may survive a disconnect. Require both connection and
    # protocol match (mv.handleMessage sets v00.m and then initializes gn1 on main).
    sget-object v9, Lr00;->k:Lr00;
    if-eqz v9, :describe
    iget-boolean v10, v9, Lr00;->i:Z
    if-eqz v10, :describe
    const/4 v1, 0x0
    sget-object v9, Lv00;->o:Lv00;
    if-eqz v9, :describe
    iget-boolean v10, v9, Lv00;->m:Z
    if-eqz v10, :describe
    sget-object v9, Lgn1;->i:Lgn1;
    if-eqz v9, :describe
    iget-object v9, v9, Lgn1;->e:Ljava/lang/Object;
    instance-of v10, v9, Lq8;
    if-eqz v10, :dual
    check-cast v9, Lq8;
    iget-object v9, v9, Lq8;->i:Lfd;
    if-eqz v9, :describe
    const/4 v1, 0x1
    iget-object v7, v9, Lfd;->a:Landroid/media/AudioTrack;
    goto :describe
    :dual
    instance-of v10, v9, Lo8;
    if-eqz v10, :describe
    check-cast v9, Lo8;
    iget-object v9, v9, Lo8;->a:Lyc;
    instance-of v10, v9, Lcd;
    if-eqz v10, :other
    check-cast v9, Lcd;
    const/4 v1, 0x2
    const/4 v3, 0x3
    iget-object v7, v9, Lcd;->a:Landroid/media/AudioTrack;
    iget-object v8, v9, Lcd;->b:Landroid/media/AudioTrack;
    goto :describe
    :other
    instance-of v10, v9, Led;
    if-eqz v10, :describe
    check-cast v9, Led;
    const/4 v1, 0x2
    iget v3, v9, Led;->v:I
    iget-object v7, v9, Led;->a:Landroid/media/AudioTrack;
    iget-object v8, v9, Led;->b:Landroid/media/AudioTrack;

    :describe
    invoke-static/range {v1 .. v8}, Lcom/carmore/carlife/RoutePanel;->snapshot(IIIILcom/carmore/carlife/RouteStatus$Port;Lcom/carmore/carlife/RouteStatus$Port;Landroid/media/AudioTrack;Landroid/media/AudioTrack;)Lcom/carmore/carlife/RouteStatus;
    move-result-object v0
    :snapshot_end
    .catch Ljava/lang/RuntimeException; {:snapshot_start .. :snapshot_end} :snapshot_unavailable
    .catch Ljava/lang/LinkageError; {:snapshot_start .. :snapshot_end} :snapshot_unavailable
    return-object v0
    :snapshot_unavailable
    move-exception v0
    const/4 v0, 0x0
    return-object v0
.end method
"""

_Y_TAIL = """    :cond_93
    invoke-virtual {p0}, Ll42;->k0()V

    .line 149
    .line 150
    .line 151
    return-void
.end method"""

_SHOW = """    iget v0, p0, Ll42;->v2:I
    const/4 v1, 0x4
    if-ne v0, v1, :cm_done
    iget-object v0, p0, Ll42;->t2:[Landroid/view/View;
    if-eqz v0, :cm_done
    array-length v2, v0
    if-le v2, v1, :cm_done
    aget-object v0, v0, v1
    iget-object v1, p0, Ll42;->w2:Landroid/widget/TextView;
    invoke-static {}, Ll42;->cmRouteSnapshot()Lcom/carmore/carlife/RouteStatus;
    move-result-object v2
    invoke-static {v0, v1, v2, p0}, Lcom/carmore/carlife/RoutePanel;->show(Landroid/view/View;Landroid/widget/TextView;Lcom/carmore/carlife/RouteStatus;Lcom/carmore/carlife/RoutePanel$Refresh;)V
    :cm_done
    return-void"""

_COUNT = '''    :cond_f3
    const-string v3, "AUDIO_TRACK_NUM"
    invoke-virtual {v3, p0}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
    move-result v4
    if-eqz v4, :cm_tts
    const/4 v4, 0x1
    invoke-static {v4}, Ll42;->cmRouteSummary(I)Ljava/lang/String;
    move-result-object v4
    return-object v4
    :cm_tts
    const-string v3, "AUDIO_TRACK_STREAM_TYPE"'''

_TTS = r"""    const-string p0, "\n"
    invoke-virtual {v8, p0}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    const/4 p0, 0x2
    invoke-static {p0}, Ll42;->cmRouteSummary(I)Ljava/lang/String;
    move-result-object p0
    invoke-virtual {v8, p0}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
"""


def _details(s):
    s = _once(s, '    :cond_f3\n    const-string v3, "AUDIO_TRACK_STREAM_TYPE"', _COUNT)
    anchor = """    .line 459
    .line 460
    .line 461
    invoke-virtual {v8}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;"""
    s = _once(s, anchor, _TTS + anchor)
    s = _label(s, 'v20',
               '★双=媒体与导航各一条轨同时出声，导航播报时媒体降到 1/3 音量、播完恢复；单=只有一条轨共用，导航一来媒体被 pause+flush 直接停掉，播完重建恢复（参数相同则不重建，媒体可能沿用导航通道）★',
               '双轨时媒体和导航分别建轨，系统通知压低音量时按设置调整。单轨共用一条，导航时会暂停媒体，播完可能沿用原通道。')
    s = _label(s, 'v22',
               '★与设置页「导航音频通道」重叠：UI 选过就以 UI 为准，本项只决定 UI 未选时的回落值；两者都走同一取值点（v149 已对齐）★',
               '此项决定双轨的导航处理模式。实际建轨按“语音与音频”中的通道设置，是否出声请试听。')
    s = _label(s, 'v18', 'TTS（导航播报）轨使用的 Android stream 类型', '双轨导航处理模式（3 和其他值分两种模式）')
    s = _label(s, 'v21', '重连生效', '切换模式需重连')
    s = _label(s, 'p0', '\n实际生效（TTS/导航路）：', '\n导航默认通道　')
    s = _label(s, 'p0', ' ⇒ 实际用 ', '　默认 ')
    s = _label(s, 'p0', '（优先于上面，现在真正用的是它）', '（建轨时优先使用）')
    return _label(s, 'p0', '实际生效：读取失败', '导航通道未确认')


def _merge_checks(main):
    # Do not collect the old report every time Help opens. Save log needs the original
    # navigation anchor until bindSettings returns. Keep b0 (phone name) in place.
    main = _once(main, '    invoke-virtual {v1}, Ll42;->S()V\n', '')
    anchor = '    invoke-static {v0}, LCarMoreDiagnostics;->bindSettings(Landroid/view/View;)V'
    main = _once(main, anchor, anchor + """

    iget-object v2, v1, Ll42;->q2:[Landroid/view/View;
    iget-object v3, v1, Ll42;->t2:[Landroid/view/View;
    invoke-static {v0, v2, v3}, Lcom/carmore/carlife/SettingsMenu;->merge(Landroid/view/View;[Landroid/view/View;[Landroid/view/View;)Landroid/view/View;
    move-result-object v2
    if-eqz v2, :cm_keep_original
    const v3, 0x7f080076
    invoke-static {v2, v3}, Lca2;->b(Landroid/view/View;I)V
    const/4 v3, 0x0
    iput-object v3, v1, Ll42;->M1:Landroid/widget/TextView;
    goto :cm_menu_ready
    :cm_keep_original
    invoke-virtual {v1}, Ll42;->S()V
    :cm_menu_ready""")
    # w0 also restores the selected page after changing the theme. Never renumber
    # the audio or button pages, and redirect only if the old page was removed.
    anchor = '    sget-object v0, Ll42;->E2:[I'
    return _once(main, anchor, """    const/4 v0, 0x7
    if-ne v2, v0, :cm_selected
    aget-object v0, v3, v2
    if-nez v0, :cm_selected
    const/4 v2, 0x0
    :cm_selected
""" + anchor)


def patch(root):
    names = {'l42.smali', 'w60.smali', 'h32.smali', 'j32.smali', 's32.smali', 'w32.smali'}
    files = {name: (root / name).read_text(encoding='utf-8') for name in names}
    main = _once(files['l42.smali'], _Y_TAIL, _Y_TAIL.replace('    return-void', _SHOW))
    main = _once(main, '# static fields', '.implements Lcom/carmore/carlife/RoutePanel$Refresh;\n\n# static fields')
    files['l42.smali'] = _merge_checks(main) + _READERS
    files['w60.smali'] = _details(files['w60.smali'])
    # Replace existing toast strings only. The original listeners and all values are preserved.
    files['h32.smali'] = _label(files['h32.smali'], 'v4', '导航播报时媒体音量将压到 ', '双轨收到降音量通知时，媒体保留 ')
    files['h32.smali'] = _label(files['h32.smali'], 'p1', '%，下次导航播报时生效', '% 音量')
    for name in ('j32.smali', 's32.smali', 'w32.smali'):
        prefix = '' if name == 'j32.smali' else '）'
        files[name] = _label(files[name], 'p1', prefix + '，下次播放时生效',
                            prefix + '，下次建音轨时使用，没变化可重连')
    for name, contents in files.items():
        (root / name).write_text(contents, encoding='utf-8')
    return names
