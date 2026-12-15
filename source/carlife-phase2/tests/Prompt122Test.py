"""Inspect both managers and the API guards in the reassembled main DEX."""
import sys
import unittest
from pathlib import Path

root = Path(sys.argv.pop(1))
helper = root/'com/carmore/carlife'
prompt = (helper/'PromptAudio.smali').read_text()


def method(s, name):
    return next(m.split('.end method')[0] for m in s.split('.method ') if name in m.splitlines()[0])


class PromptTest(unittest.TestCase):
    def test_original_write_and_focus_guard(self):
        for cl, flag in (('cd','q'), ('ed','y')):
            d = method((root/(cl+'.smali')).read_text(), ' d(I[B)V')
            self.assertEqual(d.count('->write([BII)I'),1)
            self.assertEqual(d.count('->getPlayState()'),1)
            positions = [d.index(x) for x in ('->getPlayState()', '->'+flag+':Z', '->blocked()V',
                                               '->tail(', '->before(', '->write([BII)I', '->wrote(')]
            self.assertEqual(positions,sorted(positions))
            self.assertIn('goto',d[d.index('->wrote('):])
            self.assertNotIn('->play()',d)
            self.assertNotIn('->setVolume(',d)

    def test_scope(self):
        for cl, role in (('cd','s'), ('ed','A')):
            s=(root/(cl+'.smali')).read_text()
            g=method(s,' g(IIII)V')
            self.assertIn('->'+role+':I',g[g.index('->play()V'):])
            self.assertEqual(g.count('PromptAudio;->begin('),1)
            self.assertEqual(g.count('Lgn1;->cmTrack('),1)
            self.assertIn('->summary()',method(s,' i()V'))
            self.assertNotIn('PromptAudio',method(s,' b(I[B)V'))
            self.assertNotIn('PromptAudio',(root/'q8.smali').read_text())

    def test_compatibility(self):
        self.assertNotIn('->getUnderrunCount()',prompt)
        self.assertIn('->getUnderrunCount()', (helper/'PromptAudio$Api24.smali').read_text())
        self.assertIn('->write([BIII)I',(helper/'PromptAudio$Api23.smali').read_text())
        self.assertNotIn('->write([BIII)I',prompt)
        self.assertIn('0x17',method(prompt,' tail('))
        self.assertIn('0x18',method(prompt,' count('))
        self.assertNotIn('->sleep(',prompt)
        self.assertNotIn(':[B',prompt)


if __name__ == '__main__':
    unittest.main()
