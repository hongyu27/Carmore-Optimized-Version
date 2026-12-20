"""T2 only. Bound codec input waits and keep video worker changes session-local."""
from hashlib import sha256
from render import once
from wireless import edit

OWNER = 'Lb70;->d:La70;'
DETACH = 'Lb70;->cmDetachProducer(La70;)La70;'


def swap(body, begin, end, fingerprint, change):
    i = body.index(begin)
    part = body[i:body.index(end, i)]
    if sha256(part.encode()).hexdigest() != fingerprint:
        raise ValueError('Unexpected decoder code at ' + begin)
    return once(body, part, change)


def frames(m):
    # e() can clear the volatile producer while k() holds H. Use the same
    # checked object for the first-frame pause flag.
    m = once(m, '''    .line 267
    .line 268
    iget-object v0, p0, Lb70;->d:La70;
''', '')
    # k() holds H throughout l(). The original reset loop repeated a full
    # 600/1000 ms wait forever, blocking teardown. v12 is dead after parsing.
    # D is always a multiple of 100000 us. Only a failed dequeue checks the
    # worker. A returned index must always reach the original queue path.
    m = swap(m, '    .line 283\n', '    :goto_122\n',
             '20782e2b9f1dc941301e2e9fb908a0943f59bd342bcc2ccf2dd95adcfa47cb2f',
             '''    iget-wide v5, p0, Lb70;->D:J
    long-to-int v12, v5
    :cm_poll
    iget-object v0, p0, Lb70;->b:Landroid/media/MediaCodec;
    const-wide/32 v5, 0x186a0
    invoke-virtual {v0, v5, v6}, Landroid/media/MediaCodec;->dequeueInputBuffer(J)I
    move-result v0
    if-gez v0, :cond_1df
    iget-object v5, p0, Lb70;->d:La70;
    if-eqz v5, :cm_cancel
    invoke-static {}, Ljava/lang/Thread;->currentThread()Ljava/lang/Thread;
    move-result-object v6
    if-ne v5, v6, :cm_cancel
    iget-boolean v5, v5, La70;->c:Z
    if-eqz v5, :cm_cancel
    iget-boolean v5, p0, Lb70;->P:Z
    if-nez v5, :cm_cancel
    const v5, 0x186a0
    sub-int/2addr v12, v5
    if-lez v12, :cond_1e1
    iget-boolean v5, p0, Lb70;->g:Z
    if-eqz v5, :cm_poll
    iget-wide v5, p0, Lb70;->D:J
    long-to-int v5, v5
    shr-int/lit8 v5, v5, 0x1
    if-ne v5, v12, :cm_poll
''')
    # One nonblocking fallback drain at half-budget after reset. Keep the
    # original release and first-frame bookkeeping. No per-buffer log string.
    m = swap(m, '    :cm_has_output\n', '    :try_start_144\n',
             'e55ef9da3fa6b9db6be050ecf3b60f869f6eb39869465fe8dda878c1d027974d',
             '    :cm_has_output\n')
    return swap(m, '    :cond_1d0\n', '    :cond_1df\n',
                '1466c3fa2135c5589fd266f3098adcabda114f679e6c488be0253a99b252c0e2',
                '''    :cond_1d0
    goto/16 :cm_poll
    :cm_cancel
    return-void
''')


# The instance monitor covers publication/start and compare-and-clear only.
# Never wait for H, a thread, or a codec while holding this monitor. Null
# expected is reserved for the existing explicit disconnect in e().
REMOVE = '''
.method public final cmDetachProducer(La70;)La70;
    .locals 2
    monitor-enter p0
    :try_start_detach
    iget-object v0, p0, Lb70;->d:La70;
    const/4 v1, 0x0
    if-eqz p1, :detach
    if-ne v0, p1, :stale
    :detach
    iput-object v1, p0, Lb70;->d:La70;
    goto :done
    :stale
    const/4 v0, 0x0
    :done
    monitor-exit p0
    :try_end_detach
    .catchall {:try_start_detach .. :try_end_detach} :fail
    return-object v0
    :fail
    move-exception v1
    monitor-exit p0
    throw v1
.end method
'''


def disconnect(m):
    return once(m, '''    iget-object v0, p0, Lb70;->d:La70;

    .line 86
    .line 87
    const/4 v1, 0x0

    .line 88
    iput-object v1, p0, Lb70;->d:La70;''', f'''    const/4 v1, 0x0
    invoke-virtual {{p0, v1}}, {DETACH}
    move-result-object v0''')


def publish(m):
    m = once(m, '    .registers 2', '''    .registers 2
    monitor-enter p0
    :try_start_publish''')
    m = once(m, '''    .line 11
    .line 12
    iget-object v0, p0, Lb70;->d:La70;''', '')
    return once(m, '    return-void', '''    monitor-exit p0
    :try_end_publish
    .catchall {:try_start_publish .. :try_end_publish} :failed
    return-void
    :failed
    move-exception v0
    monitor-exit p0
    throw v0''')


def worker(m):
    # A failed payload read can return well after disconnect/reconnect.
    # Retain its original early detach, but compare with the actual reader.
    clear = '    iput-object v2, v0, ' + OWNER
    m = once(m, '    .line 669\n' + clear,
             f'    invoke-virtual {{v0, v1}}, {DETACH}')
    m = once(m, '    .line 892\n' + clear, '')
    # Check again inside H. Never use the earlier diagnostic snapshot to
    # tear down a replacement. A new codec cannot be published until H exits.
    m = once(m, '    :try_start_363', f'''    :try_start_363
    invoke-virtual {{v0, v1}}, {DETACH}
    move-result-object v0
    if-eqz v0, :keep_decoder''')
    return once(m, '''    .line 904
    monitor-exit v2''', '''    :keep_decoder
    monitor-exit v2''')


def pause(m):
    # Use the existing H monitor, retaining the already-paused fast path.
    # a70.b() reenters H and calls B() only on the original pause path.
    if sha256(m.encode()).hexdigest() != '190f9f7abd7a1b4e8386f509fc282085653571a54cb17d525486da3ed9887304':
        raise ValueError('Unexpected b70.p()')
    return '''.method public final p()V
    .locals 3
    iget-object v0, p0, Lb70;->d:La70;
    if-eqz v0, :lock
    iget-boolean v2, v0, La70;->d:Z
    if-nez v2, :done
    :lock
    iget-object v1, p0, Lb70;->H:Ljava/lang/Object;
    monitor-enter v1
    :try_start_pause
    iget-object v2, p0, Lb70;->d:La70;
    if-ne v0, v2, :unlock
    if-eqz v0, :no_worker
    invoke-virtual {v0}, La70;->b()V
    goto :unlock
    :no_worker
    invoke-virtual {p0}, Lb70;->B()V
    :unlock
    monitor-exit v1
    :try_end_pause
    .catchall {:try_start_pause .. :try_end_pause} :failed
    :done
    return-void
    :failed
    move-exception v0
    monitor-exit v1
    throw v0
'''


def resume(m):
    m = once(m, '''    .line 4
    .line 5
    iget-object v0, p0, Lb70;->d:La70;''', '')
    for branch, end in [('1e','36'),('2e','52')]:
        start = '    :try_start_' + branch
        m = once(m, start, start + f'''
    iget-object v4, p0, Lb70;->d:La70;
    if-ne v0, v4, :unlock_{branch}''')
        m = once(m, f'    .line {end}\n', f'    :unlock_{branch}\n')
    return m


def patch(root):
    decoder, producer = root/'b70.smali', root/'a70.smali'
    data = decoder.read_text()
    for signature, change in [('l(I[B)V',frames), ('p()V',pause), ('w()V',resume),
                              ('z()V',publish), ('e()V',disconnect)]:
        data = edit(data, '.method public final ' + signature, change)
    reader = edit(producer.read_text(), '.method public final run()V', worker)
    decoder.write_text(data + REMOVE)
    producer.write_text(reader)
    return {decoder.name,producer.name}
