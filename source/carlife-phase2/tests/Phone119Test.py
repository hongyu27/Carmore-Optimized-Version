"""Exercise the disassembled APK, independent of branch numbering and debug lines."""
from pathlib import Path
import sys
import unittest


ROOT = Path(sys.argv.pop(1))
V13 = '--v13' in sys.argv
if V13:
    sys.argv.remove('--v13')
VERSION = 'V1.3 (124)' if V13 else 'V1.2 R9 (123)'
EVENT = 'LCarMoreDiagnostics;->event(Ljava/lang/String;)V'


def body(name, signature):
    source = (ROOT / (name + '.smali')).read_text(encoding='utf-8')
    block, = (part.split('.end method')[0] for part in source.split('.method ')[1:]
              if part.splitlines()[0].endswith(' ' + signature))
    return '\n'.join(line.strip() for line in block.splitlines()
                     if line.strip() and not line.strip().startswith(('.', ':', '#')))


class Phone119Test(unittest.TestCase):
    def test_about_version_uses_existing_localized_prefix(self):
        about = (ROOT / 'com/unifiedconnect/app/AboutActivity.smali').read_text(encoding='utf-8')
        self.assertEqual(about.count(f'const-string v17, "{VERSION[1:]}"'), 1)

    def test_distinguish_engine_run_and_local_channels_from_phone(self):
        diag = 'CarMoreDiagnostics'
        start = body(diag, 'start(Landroid/content/Context;)V')
        code = 124 if V13 else 123
        self.assertIn(f'"engine started version={code} sdk="', start)
        ready = body(diag, 'connected()V')
        self.assertIn('"local channels ready mode="', ready)
        self.assertNotIn('"session connected mode="', ready)
        self.assertIn('->connectedAt:J', ready)
        export = body(diag, 'writeSnapshot(Landroid/content/Context;Ljava/io/OutputStream;)V')
        self.assertIn(f'CarMore {VERSION} Android connection log', export)
        self.assertIn('Columns: epochMs, elapsedRealtimeMs, event', export)
        self.assertLess(export.index('"previous.log"'), export.index('"current.log"'))

    def test_protocol_reply_only_logs_match_integer(self):
        handler = body('mv', 'handleMessage(Landroid/os/Message;)V')
        self.assertIn('const-string v12, "phone protocol matchStatus="', handler)
        self.assertIn("""->getMatchStatus()I
move-result v0
new-instance v2, Ljava/lang/StringBuilder;
invoke-direct {v2, v12}, Ljava/lang/StringBuilder;-><init>(Ljava/lang/String;)V
invoke-virtual {v2, v0}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;
invoke-virtual {v2}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;
move-result-object v2
invoke-static {v4, v2}, Lta1;->b(Ljava/lang/String;Ljava/lang/String;)V
invoke-static {v2}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
const/4 v6, 0x1
if-eq v0, v6,""", handler)

    def test_device_and_video_markers_never_log_payload(self):
        handler = body('mv', 'handleMessage(Landroid/os/Message;)V')
        self.assertEqual(handler.count(EVENT), 3)
        self.assertIn("""$CarlifeDeviceInfo;
const-string v2, "phone info parsed"
invoke-static {v2}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
invoke-virtual {v0}, Lcom/baidu/carlife/protobuf/CarlifeDeviceInfoProto$CarlifeDeviceInfo;->getToken()""", handler)
        self.assertIn("""->getHeight()I
move-result v0
const-string v6, "phone video size reply"
invoke-static {v6}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
invoke-static {v5, v0}, Lcom/baidu/carlifevehicle/CarlifeActivity;->F(II)Z""", handler)

    def test_decoder_ready_does_not_claim_visible_frame(self):
        ready = body('b70', 'carLifePresent()V')
        self.assertEqual(ready.count(EVENT), 1)
        self.assertIn("""const-string v0, "decoder ready (callback or fallback)"
invoke-static {v0}, LCarMoreDiagnostics;->event(Ljava/lang/String;)V
const/16 v0, 0x7d4
invoke-static {v0}, Lui1;->a(I)V""", ready)


if __name__ == '__main__':
    unittest.main()
