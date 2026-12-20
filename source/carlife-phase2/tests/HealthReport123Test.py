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
    def test_v13_keeps_old_new_and_unknown_runs_separate(self):
        out = report(["CarMore V1.3 (124) Android connection log",
                      "1704067200000 1 engine started version=123 sdk=27", sample(1),
                      "1704067201000 2 engine started version=124 sdk=27",
                      "1704067202000 3 user ended projection; automatic reconnect paused",
                      sample(2, fds=15), "1704067203000 4 engine started version=125 sdk=27",
                      "1704067204000 5 phone sent MD_EXIT", sample(3, fds=20)])
        self.assertIn("V1.2 R9 (123)　模式 5", out)
        self.assertIn("V1.3 (124)　模式 5", out)
        self.assertIn("V1.3 (124)　用户主动退出", out)
        self.assertEqual(out.count("退出记录 1 轮"), 2)
        self.assertNotIn("连续增加", out)
        self.assertNotIn("MD_EXIT", out)
        self.assertIn("版本待核", report(["CarMore V1.3 (124) Android connection log", sample(1)]))

    def test_direct_track_diagnostics_are_numeric_and_separate_from_network_loss(self):
        event = ("1704067200000 elapsed=3 music direct type=102 rate=44100 capacityMs=1100 "
                 "targetMs=900 minMs=50 seqSkip=3 late=2 end=0")
        out = report(["wall_time_ms elapsed_ms event", event, event.replace("minMs=50", "minMs=-1"),
                      event.replace("late=2", "late=PRIVATE"), event + " extra=PRIVATE",
                      event.replace("type=102", "type=103"),
                      event.replace("seqSkip=3", "seqSkip=1234567")])
        for value in ("容量 1100", "目标 900", "最低剩余 50", "最低剩余 -1",
                      "序号跳过 3", "回退或重复 2", "不能据此认定网络丢包"):
            self.assertIn(value, out)
        self.assertEqual(out.count("容量 1100"), 2)
        self.assertNotIn("PRIVATE", out)
        self.assertNotIn("容量 1100", report([event]))

    def test_touch_wait_is_optional_and_cannot_disclose_other_tokens(self):
        extra=" downSeen=21 downBlocked=2 downMaxMs=80 usb6Count=35 usb6LockMs=2500 usb6WriteMs=4 usb6Errors=0 name=PRIVATE"
        data=report([sample(1,2,extra=extra)])
        self.assertIn("等写锁最长 2500 毫秒",data)
        self.assertIn("收到按下 21",data)
        self.assertNotIn("PRIVATE",data)
        self.assertNotIn("等写锁",report([sample(1,2)]))
        self.assertNotIn("等写锁",report([sample(1,2,extra=extra.replace("=2500","=PRIVATE"))]))

    def test_followup_does_not_erase_first_idle_or_double_count_sessions(self):
        first = sample(2,extra=" idleMs=5313 check=1").replace("playing=0","playing=2")
        second = sample(2,extra=" idleMs=15030 check=2 phone=PRIVATE")
        out = report([first,second])
        self.assertIn("退出记录 1 轮",out)
        self.assertIn("退出后 5313 毫秒",out)
        self.assertIn("复查 15030 毫秒",out)
        self.assertIn("音轨播放状态已归零",out)
        self.assertNotIn("PRIVATE",out)
        self.assertNotIn("已归零",report([second]))
        self.assertNotIn("已归零",report([first,second.replace("playing=0","playing=2")]))
        self.assertNotIn("已归零",report([first,sample(3,extra=" idleMs=15555 check=2")]))

    def test_development_actions_are_not_all_counted_as_manual_retries(self):
        lines = ["engine started version=123 sdk=27","wireless tap action=hotspot target=discovery",
                 "wireless tap action=wait target=none","wireless tap action=retry target=last",
                 "wireless retry failed stage=channels exceptions=4 first=Video error=timeout",
                 "wireless retry failed stage=channels exceptions=2 first=PRIVATE error=PRIVATE",
                 "wireless request pending; waiting for confirmation",
                 "wireless tap action=confirm target=request",
                 "video decoded=1280x720", "audio cleanup skipped workers",
                 "audio cleanup tracks=2 released=2", "audio cleanup skipped PRIVATE"]
        out = report([f"1704067200000 {n} {s}" for n,s in enumerate(lines)])
        for text in ("选择热点", "等待手机发起", "重连上次手机", "Video", "超时",
                     "收到手机请求", "车机确认", "解码可见区 1280×720", "音频线程", "已释放 2"):
            self.assertIn(text,out)
        self.assertNotIn("PRIVATE",out)

    def test_apple_diagnostics_only_show_whitelisted_numeric_values(self):
        sample = ("1704067200000 elapsed=321 music health mode=direct type=102 rx=45 gapMs=420 "
                  "idleMs=0 under=1 dropped=0 queue=2 queuedMs=150 writeMs=29 errors=0 "
                  "decDrop=0 refills=2 end=0")
        out = report(["wall_time_ms elapsed_ms event",sample,sample.replace("direct","hotspot"),
                      sample.replace("under=1","under=PRIVATE"),sample.replace("direct","PRIVATE")])
        for text in ("直连", "车机热点", "到包最大间隔 420", "欠载 1", "累计重新缓冲 2", "2024-01-01 08:00:00"):
            self.assertIn(text,out)
        self.assertEqual(out.count("到包最大间隔 420"),2)
        self.assertNotIn("PRIVATE",out)
        self.assertNotIn("未找到完整的 123",out)
        self.assertNotIn("到包最大间隔",report([sample]))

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

    def test_apple_export_guidance_without_inventing_a_session(self):
        apple = ["CarMore V1.2 R9 (123) · Android API 27 · PRIVATE",
                 "wall_time_ms elapsed_ms event",
                 "1704067200000 elapsed=10 startup target=android opened=true",
                 "1704067201000 elapsed=1010 disconnect manual transport=null"]
        out = report(iter(apple))
        for text in ("CarPlay", "CarMore-Android-", "Help", "保存日志"):
            self.assertIn(text, out)
        for text in ("启动段", "无线通过", "PRIVATE", "退出记录", "视频报警 0"):
            self.assertNotIn(text, out)
        self.assertNotIn("CarPlay", report(["123 456 random text PRIVATE"]))

    def test_timeline_without_sample_does_not_infer_cause_or_show_private_fields(self):
        events = ["engine started version=123 sdk=27", "local channels ready mode=5",
                  "SurfaceView background: pausing video and keeping projection connected",
                  "session checkpoint ageMs=60000 mode=5 backgroundVideoPaused=true",
                  "video121 no-output queued=25 gapMs=2200 PRIVATE",
                  "video121 growing-gap queued=20 released=10 spanMs=2000",
                  "video121 input-unavailable consecutive>10",
                  "phone sent MD_EXIT", "session ended mode=5 ageMs=73000"]
        out = report(f"{1704067200000+i*1000} {i} {e}" for i,e in enumerate(events))
        for text in ("未找到完整", "北京时间", "2024-01-01 08:00:01", "无线", "视频暂停请求",
                     "no-output", "growing-gap", "input-unavailable", "MD_EXIT", "73 秒"):
            self.assertIn(text, out)
        self.assertEqual(out.count("视频暂停请求"), 1)
        for text in ("PRIVATE", "微信", "自动恢复成功", "黑屏次数"):
            self.assertNotIn(text, out)

    def test_video_evidence_requires_version_and_does_not_leak_across_runs(self):
        out = report(["1704067200000 0 video121 no-output queued=10 gapMs=2100",
                      "1704067201000 1 engine started version=122 sdk=27",
                      "1704067202000 2 video121 growing-gap queued=15 released=7 spanMs=2000",
                      "1704067203000 3 engine started version=123 sdk=27",
                      "1704067204000 4 local channels ready mode=2", sample(1,2,"live"),
                      "1704067205000 5 user ended projection; automatic reconnect paused",
                      "1704067206000 6 engine started version=122 sdk=27",
                      "1704067207000 7 phone sent MD_EXIT"])
        self.assertIn("USB", out)
        self.assertIn("主动退出", out)
        self.assertIn("连接中末次", out)
        for text in ("no-output", "growing-gap", "MD_EXIT"):
            self.assertNotIn(text, out)

    def test_combined_exports_do_not_hide_android_samples(self):
        out = report(["wall_time_ms elapsed_ms event", "1704067200000 elapsed=5 activity created",
                      "CarMore V1.2 R9 (123) Android connection log", sample(2,5,"live")])
        self.assertIn("CarPlay", out)
        self.assertIn("连接中末次", out)
        self.assertNotIn("退出记录 1 轮", out)

    def test_new_header_cannot_inherit_a_previous_version(self):
        out = report(["1704067200000 1 engine started version=123 sdk=27", sample(1),
                      "CarMore V1.2 R9 (123) Android connection log",
                      "1704067201000 2 video121 no-output queued=9 gapMs=2400", sample(2)])
        self.assertNotIn("no-output", out)
        self.assertEqual(out.count("退出记录 1 轮"), 2)

    def test_bounded_events_and_missing_duration(self):
        out = report(["1704067200000 1 engine started version=123 sdk=27",
                      "1704067200000 2 local channels ready mode=2"] +
                     ["1704067201000 3 session ended mode=2 ageMs=-1"] * 80)
        self.assertNotIn("本地通道就绪", out)
        self.assertEqual(out.count("时长未知"), 80)


if __name__ == "__main__":
    unittest.main()
