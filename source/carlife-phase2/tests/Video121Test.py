"""Check the actual 121 decoder hooks after reassembly and disassembly."""
import sys
import unittest
from pathlib import Path

ROOT = Path(sys.argv.pop(1))
U011 = '--u011' in sys.argv
if U011:
    sys.argv.remove('--u011')
ACT = 'com/baidu/carlifevehicle/CarlifeActivity'
HEALTH = 'Lcom/carmore/carlife/VideoHealth;->'


def method(sig, name='b70'):
    text = (ROOT / (name+'.smali')).read_text(encoding='utf-8')
    return next(b.split('.end method')[0] for b in text.split('.method ')[1:]
                if b.splitlines()[0].endswith(' '+sig))


class Readback(unittest.TestCase):
    def ordered(self, body, *terms):
        offset = -1
        for term in terms:
            offset = body.index(term, offset+1)

    def test_session(self):
        self.ordered(method('j(Landroid/view/Surface;II)V'), 'FirstFrame;->start(', HEALTH+'start(')
        for sig in ['B()V','e()V']:
            self.ordered(method(sig),'FirstFrame;->stop(', HEALTH+'stop(')
        self.ordered(method('onPause()V',ACT),'FirstFrame;->pause()', HEALTH+'pause()')

    def test_queue(self):
        read = method('l(I[B)V')
        self.assertEqual(2,read.count('->queueInputBuffer('))
        self.assertEqual(2,read.count('->cmVideoSample('))
        self.ordered(read,'->queueInputBuffer(', '->queueInputBuffer(', 'iput p1, p0, Lb70;->q:I',
                     'invoke-direct {p0, v5, v3}, Lb70;->cmVideoSample(',
                     'iput p1, p0, Lb70;->p:I', 'const/16 p2, 0xa', 'if-le p1, p2,',
                     'invoke-direct {p0, v0, v2}, Lb70;->cmVideoSample(', 'Lb70;->t()V')

    def test_output(self):
        display = ('o(Landroid/media/MediaCodec;ILk;)V','Lk;->cmInfo:',2) if U011 else (
            'o(Landroid/media/MediaCodec;I)V','Lb70;->V:',1)
        for sig, field, releases in [('l(I[B)V','Lb70;->U:',1),display]:
            body=method(sig)
            self.assertEqual(releases,body.count('->releaseOutputBuffer(IZ)V'))
            self.assertEqual(1,body.count(HEALTH+'released('))
            self.ordered(body, 'FirstFrame;->before(', '->releaseOutputBuffer(IZ)V',
                         'FirstFrame;->after(', field,
                         'MediaCodec$BufferInfo;->flags:I', HEALTH+'released(Ljava/lang/Object;ZI)V')

    def test_only_diagnostic(self):
        body=method('cmVideoSample(Landroid/media/MediaCodec;Z)V')
        self.ordered(body,'Lb70;->J:Z','Lr00;->i:Z','->j1:Z', HEALTH+'sample(',
                     'LCarMoreDiagnostics;->event(',HEALTH+'pause()V')
        self.assertIn('.catch Ljava/lang/RuntimeException;',body)
        self.assertEqual(3,body.count('invoke-'))
        self.assertNotIn('[B',body)


if __name__=='__main__':
    unittest.main()
