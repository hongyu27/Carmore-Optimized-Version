"""Exercise vendor exceptions on the JVM and audit the final decoder DEX."""
from pathlib import Path
from subprocess import run
import sys
from tempfile import TemporaryDirectory
import unittest

ROOT = Path(sys.argv.pop(1)) if len(sys.argv) > 1 else None
SRC = Path(__file__).resolve().parents[1] / 'java/com/carmore/carlife'
CODEC = 'Landroid/media/MediaCodec;'
CLASS = 'Lcom/carmore/carlife/CodecCleanup;'
CLOSE = f'Lb70;->cmCloseCodec({CODEC}Z)V'
FIELD = 'Lb70;->b:' + CODEC


class CodecCleanupTest(unittest.TestCase):
    def test_stop_and_release(self):
        with TemporaryDirectory() as folder:
            tmp = Path(folder)
            fake = tmp / 'MediaCodec.java'
            fake.write_text('''package android.media;
public final class MediaCodec {
    public String calls = "";
    public boolean stopFails, releaseFails;
    public Runnable replace;
    public void stop() {
        calls += "S";
        if (replace != null) replace.run();
        if (stopFails) throw new IllegalStateException("private stop error");
    }
    public void release() {
        calls += "R";
        if (releaseFails) throw new UnsupportedOperationException("private release error");
    }
}
''')
            test = tmp / 'Test.java'
            test.write_text('''import android.media.MediaCodec;
import com.carmore.carlife.CodecCleanup;
public final class Test {
    static MediaCodec active;
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    public static void main(String[] args) {
        check(CodecCleanup.close(null, true) == null);
        for (int i=0; i<8; ++i) {
            boolean started = (i&1) != 0;
            MediaCodec old = active = new MediaCodec();
            old.stopFails = (i&2) != 0;
            old.releaseFails = (i&4) != 0;
            old.replace = () -> active = new MediaCodec();
            String report = CodecCleanup.close(active, started);
            check(old.calls.equals(started ? "SR" : "R"));
            if (started) check(active != old && active.calls.isEmpty());
            boolean badStop = started && old.stopFails;
            check((report != null) == (badStop || old.releaseFails));
            if (report != null) {
                check(!report.contains("private"));
                check(report.contains("stop=failed") == badStop);
                check(report.contains("release=failed") == old.releaseFails);
            }
        }
    }
}
''')
            run(['javac', '--release', '8', '-Xlint:-options', '-d', tmp,
                 SRC / 'CodecCleanup.java', fake, test], check=True)
            run(['java', '-cp', tmp, 'Test'], check=True)


@unittest.skipUnless(ROOT, 'pass a DEX readback directory to audit the actual hooks')
class Readback(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.text = (ROOT/'b70.smali').read_text()

    def method(self, sig):
        return next(b.split('.end method')[0] for b in self.text.split('.method ')[1:]
                    if b.splitlines()[0].endswith(' '+sig))

    def ordered(self, body, *terms):
        for term in terms:
            self.assertIn(term, body)
            body = body.split(term, 1)[1]

    def test_active(self):
        body = self.method('B()V')
        self.ordered(body, 'FirstFrame;->stop(', 'iget-object v0, p0, '+FIELD,
                     'VideoHealth;->stop(', 'Lb70;->A()V',
                     'iget-object v1, p0, '+FIELD, 'if-ne v0, v1,',
                     'const/4 v1, 0x0', 'iput-object v1, p0, '+FIELD,
                     '->I:Z', '->r:I', '->s:I', '->n:I', '->m:I',
                     'if-eqz v0,', 'const/4 v1, 0x1', 'invoke-static {v0, v1}, '+CLOSE)
        # Allow only the matching development observer to be cleared together
        # with the codec. The official path must still perform exactly one store.
        writes = [line.strip() for line in body.splitlines() if "iput-object" in line]
        expected = ["iput-object v1, p0, "+FIELD]
        if "->cmBindOutput(" in self.text:
            expected.append("iput-object v1, p0, Lb70;->cmOutput:Lcom/carmore/carlife/DecodedOutput;")
        self.assertEqual(expected, writes)
        self.assertNotIn('iput', body.split(CLOSE)[1])

    def test_failed_creation_or_start(self):
        body = self.method('j(Landroid/view/Surface;II)V')
        self.ordered(body, 'monitor-enter v6', 'Lb70;->B()V', 'Lb70;->c(',
                     CODEC+'->configure(', CODEC+'->start()', 'iput-object p3, p0, '+FIELD,
                     'FirstFrame;->start(', 'VideoHealth;->start(', 'Thread;->start()',
                     'if-eqz p3,', 'iget-object v0, p0, '+FIELD, 'if-ne v0, p3,',
                     'Lb70;->B()V', 'goto ', 'const/4 v0, 0x0',
                     'invoke-static {p3, v0}, '+CLOSE, 'monitor-exit v6')
        self.assertNotIn('iput-object p2, p0, '+FIELD, body)
        self.assertNotIn(CODEC+'->release()V', self.text)
        self.assertNotIn(CODEC+'->stop()V', self.text)

    def test_thread_handoff(self):
        body = self.method('j(Landroid/view/Surface;II)V')
        # The logging branch and resume branch must each use the checked object.
        self.assertEqual(1, body.count('iget-object v8, p0, Lb70;->d:La70;'))
        self.assertEqual(1, body.count('iget-object p1, p0, Lb70;->d:La70;'))
        self.ordered(body, 'iget-object p1, p0, Lb70;->d:La70;', 'if-eqz p1,',
                     'iget-boolean v0, p1, La70;->c:Z', 'if-eqz v0,',
                     'invoke-virtual {p1}, La70;->a()V', 'new-instance p1, Lk;',
                     'Thread;->start()V', '.catch Ljava/lang/RuntimeException;',
                     '.catchall ', 'monitor-exit v6')
        # Image and worker setup must reach the same instance-checked cleanup.
        handler = body.split('Thread;->start()V', 1)[1].split('.catch Ljava/lang/RuntimeException;', 1)[1]
        target = handler.split('}', 1)[1].split()[0]
        self.ordered(body, target, 'move-exception p1', 'goto ', CODEC+'->configure(',
                     '.catch Ljava/lang/Exception;', target, 'Thread;->start()V')

    def test_helper_and_diagnostics(self):
        bridge = self.method('cmCloseCodec('+CODEC+'Z)V')
        self.ordered(bridge, CLASS+'->close(', 'if-eqz v0,', 'LCarMoreDiagnostics;->event(',
                     'unInitDecoder OK~')
        helper = (ROOT / 'com/carmore/carlife/CodecCleanup.smali').read_text()
        self.assertNotIn('.field ', helper)
        self.assertEqual(1, helper.count(CODEC+'->stop()V'))
        self.assertEqual(1, helper.count(CODEC+'->release()V'))
        self.assertEqual(2, helper.count('.catch Ljava/lang/RuntimeException;'))


if __name__ == '__main__':
    unittest.main()
