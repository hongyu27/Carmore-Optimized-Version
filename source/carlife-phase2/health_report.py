#!/usr/bin/env python3
"""Summarize a single CarMore 123 Android connection log locally. No raw lines in output."""
import argparse
from collections import defaultdict
import re


FIELDS = ("session mode ageMs javaKiB nativeKiB threads fds tracks playing unknown codec "
          "videoThreads sender page channels touchMerged touchPeak touchPressure").split()
EVENT = re.compile(r"^\s*\d+\s+\d+\s+(.+)")
START = re.compile(r"engine started version=(\d+)\b")


def read_samples(lines):
    # A rotated log may start halfway through a process. Keep that group separate.
    run, previous, accept = 0, 0, True
    groups = defaultdict(dict)
    for line in lines:
        match = EVENT.match(line)
        if not match:
            continue
        event = match.group(1)
        if event.startswith("engine started"):
            start = START.match(event)
            run += 1
            previous = 0
            accept = bool(start and start.group(1) == "123")
            continue
        if not accept or not event.startswith("health123 "):
            continue
        raw = dict(token.split("=", 1) for token in event.split() if "=" in token)
        phase = raw.get("phase")
        if phase not in ("live", "idle"):
            continue
        if not all(re.fullmatch(r"-?\d{1,19}",raw.get(key, "")) for key in FIELDS):
            continue
        row = {key:int(raw[key]) for key in FIELDS}
        session = row["session"]
        if session < previous:
            run += 1
        previous = session
        groups[run, row["mode"]][session, phase] = row
    return groups


def report(lines):
    groups = read_samples(lines)
    if not groups:
        return "未找到完整的 123 资源记录。请核对版本、日志类型和投屏时间。"
    out = ["只分析当前文件。按启动记录和连接模式分组，记录不全时不推算结果。"]
    for (run, mode), samples in groups.items():
        sessions = sorted({key[0] for key in samples})
        idle = [samples[s, "idle"] for s in sessions if (s, "idle") in samples]
        out.append(f"\n启动段 {run}　模式 {mode}　退出记录 {len(idle)} 轮　未采到退出 {len(sessions)-len(idle)} 轮")
        out.append("轮次 阶段 秒 Java堆KiB 原生堆KiB 线程 句柄 音轨 播放 未知 解码器 视频线程 发送线程 页面 通道 合并 峰值 积压")
        for (s, phase), row in sorted(samples.items(), key=lambda pair: (pair[0][0], pair[0][1]=="idle")):
            name = "退出后" if phase == "idle" else "连接中末次"
            values = " ".join(str(row[k]) for k in FIELDS[3:])
            out.append(f"{s} {name} {row['ageMs']//1000} {values}")
            if phase == "idle":
                flags = [text for key,text in (("codec","仍有解码器引用"),("videoThreads","仍有视频线程"),
                         ("playing","仍有音轨播放"),("channels","仍有通道引用")) if row[key]>0]
                if flags:
                    out.append("  建议复查　" + "，".join(flags))
        if len(idle) >= 3:
            for key,label in (("fds","文件句柄"),("threads","线程数"),("javaKiB","Java 堆 KiB"),
                              ("nativeKiB","原生堆 KiB"),("tracks","已初始化音轨")):
                a,b,c = (r[key] for r in idle[-3:])
                if 0 <= a < b < c:
                    out.append(f"建议复查　最近 3 条退出记录的{label}连续增加 {a} → {c}")
    out.append("\n每轮只列最后一次连接中和退出后记录。-1 表示不可读。触控合并、峰值、积压按进程累计。")
    out.append("退出后保留页面或共用发送线程可能正常。增长提示仅供复核，无法单凭这些数字认定泄漏。")
    return "\n".join(out)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="本地汇总一份 CarMore 123 安卓连接日志")
    parser.add_argument("file",help="安卓 Help 导出的 txt 文件")
    args = parser.parse_args()
    try:
        with open(args.file, encoding="utf-8-sig", errors="replace") as src:
            print(report(src))
    except OSError:
        parser.error("无法读取日志，请确认文件和读取权限。")
