"""Only synthetic counters, never require a private vehicle log."""
import sys
import unittest
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from health_report import report


def sample(session, mode=5, phase="idle", fds=10, extra=""):
    return (f"1122 3344 health123 session={session} phase={phase} mode={mode} ageMs=8100 "
            f"javaKiB=2048 nativeKiB=1024 threads=17 fds={fds} tracks=0 playing=0 "
            "unknown=0 codec=0 videoThreads=0 sender=1 page=1 channels=0 "
            "touchMerged=3 touchPeak=4 touchPressure=0" + extra)


class Report(unittest.TestCase):
    def test_grouping_and_growth(self):
        lines = [sample(1), sample(2,2), sample(3, fds=12), sample(3, fds=12), sample(4, fds=14)]
        out = report(lines)
        self.assertIn("文件句柄连续增加 10 → 14",out)
        self.assertEqual(out.count("退出记录 3 轮"),1)
        self.assertIn("退出记录 1 轮",out)

    def test_no_cross_process_or_unknown(self):
        start = "11 22 engine started version=123 sdk=24"
        for sep in ([start],["11 22 engine started version=121 sdk=37",start]):
            out = report([sample(1),sample(2,fds=12)]+sep+[sample(3,fds=14)])
            self.assertNotIn("连续增加",out)
        self.assertNotIn("连续增加",report([sample(1,fds=-1),sample(2),sample(3,fds=20)]))

    def test_missing_idle_and_malformed(self):
        out = report(["11 22 health123 session=5 phone=PRIVATE",sample(1,phase="live"),
                      sample(2,extra=" phone=PRIVATE").replace("codec=0","codec=1")])
        self.assertNotIn("PRIVATE",out)
        self.assertIn("未采到退出 1 轮",out)
        self.assertIn("仍有解码器引用",out)
        self.assertIn("未找到",report(["11 22 engine started version=122 sdk=23",sample(1)]))

    def test_reset_and_incomplete(self):
        self.assertNotIn("连续增加",report([sample(3),sample(4,fds=12),sample(1,fds=14)]))
        self.assertIn("未找到",report([sample(1).split("touchPressure")[0]]))


if __name__ == "__main__":
    unittest.main()
