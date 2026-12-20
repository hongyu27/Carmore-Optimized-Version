#!/usr/bin/env python3
"""Summarize CarMore 123/124 Android or CarPlay logs locally. No raw lines in output."""
import argparse
from collections import defaultdict, deque
from datetime import datetime, timedelta, timezone
import re


FIELDS = ("session mode ageMs javaKiB nativeKiB threads fds tracks playing unknown codec "
          "videoThreads sender page channels touchMerged touchPeak touchPressure").split()
TOUCH = ("downSeen", "downBlocked", "downMaxMs")
USB_TOUCH = ("usb6Count", "usb6LockMs", "usb6WriteMs", "usb6Errors")
EVENT = re.compile(r"^\s*(\d+)\s+\d+\s+(.+)")
START = re.compile(r"engine started version=(\d+)\b")
VERSIONS = {"123": "V1.2 R9 (123)", "124": "V1.3 (124)"}
BEIJING = timezone(timedelta(hours=8))
MODES = {"2": "USB", "5": "无线"}
EVENT_NAMES = {
    "SurfaceView background: pausing video and keeping projection connected":
        "车机页面进入后台，发起视频暂停请求",
    "wireless tap action=hotspot target=discovery": "选择热点，等待发现手机",
    "wireless tap action=wait target=none": "暂无有效目标，等待手机发起",
    "wireless tap action=retry target=last": "点击重连上次手机",
    "wireless tap action=confirm target=request": "车机确认手机请求",
    "wireless tap action=manual target=typed": "手动指定无线连接目标",
    "wireless request pending; waiting for confirmation": "收到手机请求，等待车机确认",
    "wireless manual hold; listening for requests only": "保持暂停，只听取手机请求",
    "wireless retry failed stage=address": "重连时未取得有效地址",
    "wireless retry failed stage=channels": "无线通道未能建成",
    "audio cleanup skipped workers": "音频线程尚未结束，跳过清理",
    "audio cleanup skipped ownership": "连接状态不允许清理音轨",
    "audio cleanup skipped stale": "旧播放器不再匹配，跳过清理",
    "audio cleanup skipped submission": "未能提交音轨释放任务",
    "phone sent MD_EXIT": "收到手机退出指令 MD_EXIT",
    "user ended projection; automatic reconnect paused": "用户主动退出",
}
VIDEO_ALERT = re.compile(r"video121 (no-output|growing-gap|input-unavailable)\b")


def describe(event):
    # Only fixed labels and validated numbers may leave the log reader.
    if event in EVENT_NAMES:
        return EVENT_NAMES[event]
    failure = re.fullmatch(r"wireless retry failed stage=channels exceptions=([0-6]) "
                           r"first=(Cmd|Video|Media|TTS|VR|Touch|other|none) "
                           r"error=(timeout|unreachable|connect|permission|other|none)",event)
    if failure:
        reason = {"timeout":"超时", "unreachable":"网络不可达", "connect":"连接异常",
                  "permission":"权限受限", "other":"其他异常", "none":"未记录异常"}[failure[3]]
        return f"未建成无线通道，异常 {failure[1]} 条，首条 {failure[2]} {reason}"
    audio = re.fullmatch(r"audio cleanup tracks=([0-2]) released=([0-2])",event)
    if audio and audio[1] >= audio[2]:
        return f"音轨清理，待释放 {audio[1]}，已释放 {audio[2]}" + ("，建议复查" if audio[1] != audio[2] else "")
    size = re.fullmatch(r"video (decoded|request|reply)=(\d{1,5}x\d{1,5})",event)
    if size:
        return {"decoded":"解码可见区", "reply":"手机回复", "request":"车机请求"}[size[1]]+" "+size[2].replace("x", "×")
    alert = VIDEO_ALERT.match(event)
    if alert:
        return "视频诊断 " + alert[1]
    ready = re.fullmatch(r"local channels ready mode=(\d+)", event)
    if ready:
        return MODES.get(ready[1], "其他接法") + " 本地通道就绪"
    end = re.fullmatch(r"session ended mode=(\d+) ageMs=(-?\d{1,15})", event)
    if end:
        age = int(end[2])
        duration = f"{age//1000} 秒" if age >= 0 else "时长未知"
        return f"{MODES.get(end[1], '其他接法')} 连接结束，{duration}"


def clock_label(value):
    if len(value) != 13:
        return "时间未知"
    return datetime.fromtimestamp(int(value)//1000, BEIJING).strftime("%Y-%m-%d %H:%M:%S")


def apple_music(line):
    # Only parse the compact, numeric counter schema. Never echo raw event text.
    fields = line.strip().split()
    if len(fields) < 4 or fields[2] != "music":
        return None
    if not re.fullmatch(r"\d{13}", fields[0]) or not re.fullmatch(r"elapsed=\d+",fields[1]):
        return None
    raw = dict(item.split("=",1) for item in fields[4:] if "=" in item)
    if raw.get("type") not in {"100","102","103"} or raw.get("end") not in {"0","1"}:
        return None
    ending = " 收尾" if raw["end"] == "1" else ""
    if fields[3] == "direct" and len(fields) == 12 and raw["type"] in {"100", "102"}:
        keys = "rate capacityMs targetMs minMs seqSkip late".split()
        if not all(re.fullmatch(r"-1|[0-9]{1,6}",raw.get(k,"")) for k in keys):
            return None
        return (f"{clock_label(fields[0])}　Wi-Fi 直连 {raw['type']}{ending}　采样率 {raw['rate']} Hz，"
                f"音轨容量 {raw['capacityMs']} 毫秒，目标 {raw['targetMs']} 毫秒，"
                f"播放中最低剩余 {raw['minMs']} 毫秒，序号跳过 {raw['seqSkip']}，回退或重复 {raw['late']}")
    mode = {"direct":"Wi-Fi 直连","hotspot":"车机热点"}.get(raw.get("mode"))
    if len(fields) != 18 or fields[3] != "health" or not mode:
        return None
    keys = "rx gapMs idleMs under dropped queue queuedMs writeMs errors decDrop refills".split()
    if not all(re.fullmatch(r"-1|\d{1,6}",raw.get(k,"")) for k in keys):
        return None
    return (f"{clock_label(fields[0])}　{mode} {raw['type']}{ending}　收包 {raw['rx']}，"
            f"到包最大间隔 {raw['gapMs']} 毫秒，欠载 {raw['under']}，队列丢弃 {raw['dropped']}，"
            f"预存约 {raw['queuedMs']} 毫秒，写入最长 {raw['writeMs']} 毫秒，写入错误 {raw['errors']}，"
            f"累计重新缓冲 {raw['refills']}")


def scan(lines, music=None):
    # A rotated log may start halfway through a process. Keep that group separate.
    # Unknown versions can contribute explicit health123 samples, never generic events.
    run, previous, version = 0, 0, None
    apple = False
    timeline = deque(maxlen=80)
    groups = defaultdict(dict)
    for line in lines:
        if line.strip() == "wall_time_ms elapsed_ms event":
            apple = True
            version = "apple"
            continue
        if line.startswith("CarMore ") and line.rstrip().endswith(" Android connection log"):
            # A second, truncated export cannot inherit the previous process.
            if run or groups:
                run += 1
            previous, version = 0, None
            continue
        if version == "apple" and music is not None and " music " in line:
            label = apple_music(line)
            if label:
                music.append(label)
            continue
        match = EVENT.match(line)
        if not match:
            continue
        event = match[2]
        if event.startswith("engine started"):
            start = START.match(event)
            run += 1
            previous = 0
            version = start[1] if start else "older"
            continue
        if version is not None and version not in VERSIONS:
            continue
        if not event.startswith("health123 "):
            # Older builds also used video121. Require a known process start.
            if version in VERSIONS and (label := describe(event)):
                timeline.append(f"{clock_label(match[1])}　启动段 {run}　{VERSIONS[version]}　{label}")
            continue
        raw = dict(token.split("=", 1) for token in event.split() if "=" in token)
        phase = raw.get("phase")
        if phase not in ("live", "idle"):
            continue
        if not all(re.fullmatch(r"-?\d{1,19}",raw.get(key, "")) for key in FIELDS):
            continue
        row = {key:int(raw[key]) for key in FIELDS}
        for optional in (TOUCH, USB_TOUCH):
            if all(re.fullmatch(r"\d{1,15}",raw.get(k, "")) for k in optional):
                row.update({k:int(raw[k]) for k in optional})
        if phase == "idle" and re.fullmatch(r"\d{1,15}", raw.get("idleMs", "")):
            row["idleMs"] = int(raw["idleMs"])
            if raw.get("check") == "2":
                phase = "review"
        session = row["session"]
        if session < previous:
            run += 1
            version = None
        previous = session
        if version in VERSIONS:
            row["version"] = int(version)
        groups[run, row["mode"]][session, phase] = row
    return groups, timeline, apple


def read_samples(lines):
    return scan(lines)[0]


def report(lines):
    music = deque(maxlen=80)
    groups, timeline, apple = scan(lines, music)
    out = []
    if music:
        out.append("CarPlay 无线音乐记录（北京时间，最近 80 条）")
        out.extend(music)
        out.append("累计次数不能逐行相加。-1 表示不可读。数据间隔和退出时的欠载不能单独证明听感卡顿。")
        if any("序号跳过" in item for item in music):
            out.append("序号跳过、回退或重复只反映送入播放器的顺序，不能据此认定网络丢包。")
        if not groups and not timeline:
            return "\n".join(out)
    elif apple:
        if not groups and not timeline:
            return ("检测到 CarPlay 日志，无法核对本次 CarLife 投屏。"
                    "请在车机 CarMore 的「安卓手机 → Help → 保存日志」导出 CarMore-Android-…txt。")
        out.append("文件内另有 CarPlay 日志，已排除苹果端事件。")
    if timeline:
        out.append("近期安卓事件（北京时间，最多 80 条，仅列明确标有 123 或 124 启动的记录）")
        out.extend(timeline)
        out.append("未记录的短暂切换仍可能发生。视频诊断无法单独证明黑屏、实际延迟或切换原因。")
    if not groups:
        out.append("未找到完整的 123 或 124 资源记录。请核对版本、日志类型和投屏时间。")
        return "\n".join(out)
    out.append("只分析当前文件。按启动记录和连接模式分组，记录不全时不推算结果。")
    for (run, mode), samples in groups.items():
        sessions = sorted({key[0] for key in samples})
        idle = [samples.get((s, "review"), samples.get((s, "idle"))) for s in sessions]
        idle = [r for r in idle if r is not None]
        version = VERSIONS.get(str(next(iter(samples.values())).get("version")), "版本待核")
        out.append(f"\n启动段 {run}　{version}　模式 {mode}　退出记录 {len(idle)} 轮　未采到退出 {len(sessions)-len(idle)} 轮")
        out.append("轮次 阶段 秒 Java堆KiB 原生堆KiB 线程 句柄 音轨 播放 未知 解码器 视频线程 发送线程 页面 通道 合并 峰值 积压")
        order = {"live": 0, "idle": 1, "review": 2}
        for (s, phase), row in sorted(samples.items(), key=lambda pair: (pair[0][0], order[pair[0][1]])):
            name = {"live": "连接中末次", "idle": "退出后", "review": "复查"}[phase]
            if "idleMs" in row:
                name += f" {row['idleMs']} 毫秒"
            values = " ".join(str(row[k]) for k in FIELDS[3:])
            out.append(f"{s} {name} {row['ageMs']//1000} {values}")
            if TOUCH[0] in row:
                out.append(f"  收到按下 {row['downSeen']} 次，起手过滤 {row['downBlocked']} 次，"
                           f"系统事件到触控入口最长 {row['downMaxMs']} 毫秒")
            if row["mode"] == 2 and USB_TOUCH[0] in row:
                out.append(f"  USB 第六通道写入 {row['usb6Count']} 包，等写锁最长 {row['usb6LockMs']} 毫秒，"
                           f"写入最长 {row['usb6WriteMs']} 毫秒，失败 {row['usb6Errors']} 包。车机端累计，不能证明手机已执行。")
            if phase != "live":
                first = samples.get((s, "idle"))
                if phase == "review" and first and first.get("idleMs", row["idleMs"]) < row["idleMs"] and (
                        first["playing"] > 0 and row["playing"] == 0 and row["unknown"] == 0):
                    out.append("  复查时音轨播放状态已归零")
                if phase == "idle" and (s, "review") in samples:
                    continue
                flags = [text for key,text in (("codec","仍有解码器引用"),("videoThreads","仍有视频线程"),
                         ("playing","音轨仍显示播放"),("channels","仍有通道引用")) if row[key]>0]
                if flags:
                    out.append("  建议复查　" + "，".join(flags))
        if len(idle) >= 3:
            for key,label in (("fds","文件句柄"),("threads","线程数"),("javaKiB","Java 堆 KiB"),
                              ("nativeKiB","原生堆 KiB"),("tracks","已初始化音轨")):
                a,b,c = (r[key] for r in idle[-3:])
                if 0 <= a < b < c:
                    out.append(f"建议复查　最近 3 条退出记录的{label}连续增加 {a} → {c}")
    out.append("\n每轮列末次连接中采样、退出后采样和可用的复查记录。-1 表示不可读。触控合并、峰值、积压按进程累计。")
    out.append("退出后保留页面或共用发送线程可能正常。增长提示仅供复核，无法单凭这些数字认定泄漏。")
    return "\n".join(out)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="本地汇总 CarMore 123 或 124 安卓连接和 CarPlay 无线音乐记录")
    parser.add_argument("file",help="安卓 Help 或 CarPlay 诊断与日志导出的 txt 文件")
    args = parser.parse_args()
    try:
        with open(args.file, encoding="utf-8-sig", errors="replace") as src:
            print(report(src))
    except OSError:
        parser.error("无法读取日志，请确认文件和读取权限。")
