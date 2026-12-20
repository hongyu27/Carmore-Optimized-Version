"""Check the integration after assembling and decoding the development DEX."""
from Gesture121Test import method
import unittest


REC = 'CarMoreProjectionRecovery'
CLEANUP = REC + '$Cleanup'
RETIRE = 'com/carmore/carlife/AudioRetirement'


class CleanupT2Test(unittest.TestCase):
    def ordered(self, body, *fragments):
        pos = 0
        for fragment in fragments:
            pos = body.index(fragment, pos) + len(fragment)

    def test_flow_and_worker_identity(self):
        self.ordered(method('gn1', ' c()V'), 'new-instance v1, Ld;', 'new-instance v1, Lg;',
                     'iput-object v1, p0, Lgn1;->d:')
        self.ordered(method('gn1', ' f()V'), 'Ltf1;->c:Lx00;', 'Lxj1;->d:Lx00;',
                     'Lwf2;->d:Lx00;', 'Le;->d()V', 'Lgn1;->cmWatchAudio()V')
        watch = method('gn1', ' cmWatchAudio()V')
        self.ordered(watch, 'Lgn1;->d:', 'Ltf1;->c:Lx00;', 'Lxj1;->d:Lx00;',
                     'Lwf2;->d:Lx00;', 'Ld;->e:Lc;', 'Ld;->f:Lc;', 'Ld;->g:Lc;',
                     'Lg;->e:Lf;', 'Lg;->f:Lf;', 'Lg;->g:Lf;', 'invoke-static/range {v0 .. v6}',
                     'AudioRetirement;->watch(')
        for flow in ['d', 'g']:
            self.assertEqual(method(flow, ' d()V').count('->start()V'), 3)

    def test_main_callback_before_unlock(self):
        self.ordered(method(CLEANUP, ' <init>('), '->retry:J', 'Lgn1;->i:Lgn1;',
                     'Lgn1;->d:', '->cmFlow:')
        handoff = method(CLEANUP, ' complete()V')
        self.ordered(handoff, 'iget-object v0, p0,', '->cmFlow:', 'iput-object v1, p0,',
                     '->cmFlow:', '->cmRetireAudio(', 'monitor-enter', '->access$602(Z)Z',
                     'monitor-exit', 'Lv00;->k(I)V')
        self.assertIn('->event(', method(CLEANUP, ' audioResult('))
        self.assertNotIn('->cmRetireAudio(', method(CLEANUP, ' run()V'))

    def test_disconnect_guards(self):
        detach = method(REC, ' cmRetireAudio(')
        self.ordered(detach, '->myLooper()', '->getMainLooper()', 'if-ne ', '->cleaning:Z',
                     'Lr00;->h:Z', 'Lr00;->i:Z', '->activeSocketAttempt:', 'Lgn1;->d:',
                     'if-ne v1, p0,', 'AudioRetirement;->blocked(', 'if-nez v2,',
                     '->recovery:', 'Lgn1;->e:', 'Ld;->d:Lp8;', 'if-ne v1, v0,',
                     'Lo8;->a:Lyc;', 'Lcd;->cmRetire(', 'Led;->cmRetire(',
                     'Lg;->d:Lp8;', 'if-ne v1, v0,', 'Lq8;->i:Lfd;', 'Lfd;->cmRetire(')
        for term in ['->stop(', '->release(', '->join(', '->sleep(', '->interrupt(',
                     'Lcd;->C:', 'Led;->L:', 'Lfd;->i:']:
            self.assertNotIn(term, detach)

    def test_slots_are_cleared_and_restorable(self):
        for name in ('cd', 'ed', 'fd'):
            part = method(name, ' cmRetire(')
            self.ordered(part, 'iget-object v0, p0,', 'iput-object v2, p0,',
                         'AudioRetirement;->submit(', 'if-nez v3,', 'iput-object v0, p0,',
                         'audio cleanup skipped submission')
            if name != 'fd':
                self.ordered(part, 'iget-object v1, p0,', 'iput-object v2, p0,',
                             'AudioRetirement;->submit(', 'iput-object v1, p0,',
                             'return-void', '->cmPrompt:', 'Ducking;->release(')
                self.assertIn('->a:Landroid/media/AudioTrack;', method(name, ' h(III)V'))
                self.assertIn('->b:Landroid/media/AudioTrack;', method(name, ' g(IIII)V'))
            else:
                self.assertNotIn('->b:Landroid/media/AudioTrack;', part)
                self.assertIn('->a:Landroid/media/AudioTrack;', method(name, ' a(IIII)V'))

    def test_retirement_task_is_detached(self):
        run = method(RETIRE, ' run()V')
        self.assertIn('->audioResult(', run)
        self.assertEqual(run.count('->release('), 2)
        self.ordered(method(RETIRE, ' release('), '->pause()', '->flush()', '->release()')
        for term in ('Lgn1;', 'Lcd;', 'Led;', 'Lfd;', 'Ducking;', '->start(', '->join('):
            self.assertNotIn(term, run)

    def test_one_late_worker_grace(self):
        worker = method(CLEANUP, ' run()V')
        self.ordered(worker, 'cleanup completed: decoder', 'Ljn;->e()V',
                     '->cmFlow:', 'AudioRetirement;->needsGrace(', 'if-eqz ',
                     '0x3c', '->postDelayed(', 'if-eqz ', 'return-void', '->post(')
        self.assertEqual(worker.count('->postDelayed('), 1)
        self.assertNotIn('->needsGrace(', method(CLEANUP, ' complete()V'))
        for op in ('->sleep(', '->join(', '->wait(', '->postDelayed('):
            self.assertNotIn(op, method(RETIRE, ' needsGrace('))

    def test_dual_music_only(self):
        for name, flag in (('cd', 'o'), ('ed', 'w')):
            write = method(name, ' b(I[B)V')
            self.ordered(write, '->getPlayState()', '->'+flag+':Z', '->cmMusicBytes(')
            self.assertEqual(write.count('->cmMusicBytes('), 1)
            self.assertNotIn('->cmMusicBytes(', method(name, ' d(I[B)V'))
            gate = method(name, ' cmMusicBytes(')
            self.ordered(gate, '->cmMusicActive(', '->first(', 'if-lez ', 'if-ge ',
                         'monitor-enter', '->'+flag+':Z', 'monitor-exit', 'if-eqz ',
                         '->a:Landroid/media/AudioTrack;', 'if-ne ', '->cmMusicActive(',
                         'if-eqz ', '->SDK_INT:I', '->tail(')
            self.assertEqual(gate.count('->tail('), 1)
            for op in ('->sleep(', '->wait(', '->play(', '->setVolume(', '->requestAudioFocus('):
                self.assertNotIn(op, gate)
        audit = method('ed', ' b(I[B)V')
        self.ordered(audit, '->cmMusicBytes(', 'move-result v0', 'sub-int p1, p1, v0',
                     '->i:J', 'move p1, v0', '->h:J', 'int-to-long v7, p1', '->h:J',
                     'AudioTrack incomplete')
        self.assertNotIn('->cmMusicBytes(', method('q8', ' e(I[B)V'))

    def test_music_owned_by_active_writer(self):
        self.ordered(method(REC, ' cmMusicActive('), '->cleaning:Z', '->pendingLoss:Z',
                     '->stopped:Z', 'Lr00;->i:Z', 'Lgn1;->d:', 'Ld;->e:Lc;',
                     '->currentThread()', 'move-result-object v2', 'if-ne v1, v2,',
                     'Ld;->d:Lp8;', 'Lo8;->f:Z', 'if-nez v1,', 'Lo8;->e:Z', 'if-eqz v1,',
                     'Lo8;->g:Z', 'if-nez v1,', 'Lo8;->a:Lyc;', 'if-ne v0, p0,')
        music = 'com/carmore/carlife/MusicWrite'
        self.assertEqual(method(music, ' first(').count('->write([BII)I'), 1)
        self.assertNotIn('->write([BIII)I', method(music, ' tail('))
        self.assertIn('0x17', method(music, ' tail('))
        self.assertEqual(method(music+'$Api23', ' tail(').count('->write([BIII)I'), 1)


if __name__ == '__main__':
    unittest.main()
