"""Check F7 hooks after the 116 DEX has been rebuilt and decoded again."""
from pathlib import Path
import sys
import unittest

ROOT = Path(sys.argv.pop(1))
TRACK = 'Landroid/media/AudioTrack;'
LOG = 'Lcom/carmore/carlife/AudioRouteLog;->'


def method(name, sig):
    text = (ROOT/(name+'.smali')).read_text(encoding='utf-8')
    return next(part.split('.end method')[0] for part in text.split('.method ')[1:]
                if part.splitlines()[0].endswith(' '+sig))


class AudioRouteTests(unittest.TestCase):
    def ordered(self, body, *terms):
        offset = -1
        for term in terms:
            offset = body.index(term, offset + 1)

    def test_capability(self):
        body = method('em0', 'a()V')
        self.ordered(body, '->clear()V', 'sput v1, Lem0;->cmTransfer:I',
                     '"AUDIO_TRANSMISSION_MODE"', 'Lov;->E(Ljava/lang/String;)I',
                     'move-result v3', 'sput v3, Lem0;->cmTransfer:I',
                     'invoke-static {v3}, Ljava/lang/Integer;->valueOf(I)')
        self.assertEqual(2, body.count('->cmTransfer:'))

    def test_player(self):
        body = method('gn1', 'c()V')
        self.ordered(body, '"AUDIO_TRACK_NUM"', 'Lo8;-><init>', 'Lq8;-><init>',
                     'Lgn1;->e:', 'Ld;-><init>', 'Lg;-><init>', 'Lgn1;->d:',
                     'invoke-static {v2}, Lgn1;->cmAudioPlayer(Z)V')
        self.assertEqual(1, body.count('->cmAudioPlayer('))
        body = method('gn1', 'cmAudioPlayer(Z)V')
        self.ordered(body, '"AUDIO_TRANSMISSION_MODE"', 'Lov;->E(Ljava/lang/String;)I',
                     'const/4 v0, -0x1', 'Lem0;->cmTransfer:I', LOG+'player(ZII)',
                     'LCarMoreDiagnostics;->event(')
        self.assertEqual(3, body.count('invoke-'))

    def test_shared(self):
        body = method('fd', 'a(IIII)V')
        self.ordered(body, 'Lxc;->a(', 'iget-object p1, p0, Lfd;->a:'+TRACK,
                     TRACK+'->play()V', 'invoke-static {p1, p4}, Lgn1;->cmTrack(')
        self.assertEqual(1, body.count('->cmTrack('))

    def test_dual_music(self):
        for name in ['cd', 'ed']:
            for sig in ['f()V', 'h(III)V']:
                body = method(name, sig)
                self.assertEqual(1, body.count('->cmTrack('))
                self.ordered(body, TRACK+'->play()V', 'L'+name+';->a:'+TRACK,
                             'const/4 v1, 0x3', 'invoke-static {v0, v1}, Lgn1;->cmTrack(')
            self.assertNotIn('->cmTrack(', method(name, 'b(I[B)V'))

    def test_track_observer(self):
        body = method('gn1', 'cmTrack('+TRACK+'I)V')
        self.ordered(body, LOG+'route('+TRACK+'I)', 'if-eqz v0,', 'LCarMoreDiagnostics;->event(')
        self.assertEqual(2, body.count('invoke-'))
        for sig in ['cmAudioPlayer(Z)V', 'cmTrack('+TRACK+'I)V']:
            body = method('gn1', sig)
            self.assertIn('.catch Ljava/lang/RuntimeException;', body)
            self.assertIn('.catch Ljava/lang/LinkageError;', body)
            self.assertNotIn('[B', body)


if __name__ == '__main__':
    unittest.main()
