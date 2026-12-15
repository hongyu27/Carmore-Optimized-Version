"""Check 123's bridge ownership rules on the reassembled DEX."""
from pathlib import Path
import re
import sys
import unittest


writer = (Path(sys.argv.pop(1))/'m.smali').read_text()


def method(signature):
    return next(block.split('.end method')[0] for block in writer.split('.method ')[1:]
                if block.splitlines()[0].endswith(' ' + signature))


class Bridge123Test(unittest.TestCase):
    def test_stop_cannot_be_undone_by_run(self):
        run = method('run()V')
        self.assertNotIn('iput-boolean', run)
        self.assertIn('.field public volatile d:Z', writer)
        self.assertEqual(run.count('->accept()'), 1)
        self.assertEqual(run.count('Lo;->cmWrite('), 1)
        self.assertEqual(run.count('Lr00;->cmResetWriter('), 2)
        self.assertNotIn('monitor-enter', run)

    def test_stop_closes_all_handles_independently(self):
        stop = method('a()V')
        self.assertLess(stop.index('Lm;->d:Z'), stop.index('Lm;->c:'))
        self.assertEqual(stop.count('Lm;->cmClose('), 4)
        self.assertEqual(stop.count('->interrupt()'), 1)
        self.assertNotIn('monitor-enter', stop)
        close = method('cmClose(Ljava/io/Closeable;)V')
        self.assertIn('Ljava/io/Closeable;->close()V', close)
        self.assertIn('.catch Ljava/lang/Exception;', close)
        self.assertNotIn('Lr00;', close)

    def test_late_socket_or_stream_is_closed_and_dropped(self):
        run = method('run()V')
        for field in ('C0', 'D0', 'E0'):
            with self.subTest(field=field):
                self.assertIn('.field public volatile '+field+':', writer)
                stores = re.findall(r'iput-object (\w+), p0, Lm;->'+field+':', run)
                self.assertEqual(len(stores), 2)
                block = run.split('Lm;->'+field+':', 1)[1]
                self.assertRegex(block, r'(?s)^\S+\s+iget-boolean (\w+), p0, Lm;->d:Z\s+'
                                 r'if-nez \1, :\w+\s+invoke-static \{'+stores[0]+r'\}, '
                                 r'Lm;->cmClose\(Ljava/io/Closeable;\)V\s+const/4 (\w+), 0x0\s+'
                                 r'iput-object \2, p0, Lm;->'+field+r':\S+\s+return-void')


if __name__ == '__main__':
    unittest.main()
