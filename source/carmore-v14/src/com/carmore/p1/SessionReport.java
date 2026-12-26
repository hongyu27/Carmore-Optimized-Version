// SPDX-License-Identifier: GPL-3.0-only
package com.carmore.p1;

import java.util.List;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads a single bounded Manual.log history. Only known labels and numbers leave this class. */
final class SessionReport {
    private static final int[] PORTS = {7240, 8240, 9240, 9241, 9242, 9340};
    static final String ROUND = "((?:V1\\.4|P1(?:\\.(?:[1-9]|1[0-8]))?) #[0-9]{1,6})";
    private static final Pattern LINE = Pattern.compile(
            ROUND + " \\+([0-9]{1,15})ms (.+)");
    private static final String PROFILE = "(标准 SPP|百度 SPP\\+)";
    private static final Pattern OLD_TRY = Pattern.compile("连接已配对手机的蓝牙 SPP，第 ([1-3]) 次");
    private static final String MANUAL_RETRY = "手动重试 · 沿用本次所选手机";
    private static final String SCAN_ACCEPTED = "系统已受理直连发现";
    private static final String SCAN_STOPPED = "系统已停止直连发现，等待成组";
    private static final String SCAN_RETRY = "直连发现已停止，尝试恢复一次";
    private static final String SCAN_REJECTED = "直连发现恢复未受理，继续等待成组";
    private static final Pattern TRY = Pattern.compile("连接" + PROFILE + "，第 ([1-3])/3 次");
    private static final Pattern OPEN = Pattern.compile(PROFILE + " 已连接，耗时 ([0-9]{1,10})ms，等待手机查询能力");
    private static final Pattern FAIL = Pattern.compile(PROFILE + " 第 ([1-3]) 次，([0-9]{1,10})ms，(.+)");
    private static final Pattern INFO = Pattern.compile("已应答无线能力 ([23])，频段 ([01])，等待目标查询");
    private static final Pattern GROUP = Pattern.compile(
            "直连已成组，车机为(组主|客户端)，接口 [^，]+(?:，([0-9]{4,5}) MHz)?");
    private static final Pattern ASK = Pattern.compile("已成组，正在获取手机地址，第 ([1-5]) 次");
    private static final Pattern TCP = Pattern.compile("TCP ([0-9]{4}) 已(连接|重连|登记) · ([1-6])/6(?:，等待视频)?");
    private static final String BIND_PORT = "(7240|8240|9240|9241|9242|9340)";
    private static final Pattern BIND = Pattern.compile("直连接口绑定失败，端口 " + BIND_PORT);
    private static final String BIND_STAGE = "(?:网络匹配|接口枚举|目标网卡|其他网卡|路由校验|网络绑定|本地绑定|地址核验|会话检查|绑定完成)";
    private static final String BIND_RESULT = "(?:EPERM|EACCES|EINVAL|ENODEV|ENETDOWN|ENETUNREACH|EADDRNOTAVAIL"
            + "|EADDRINUSE|EBADF|ENOENT|其他系统错误|权限|套接字|读写|状态|成功|兼容成功)";
    private static final Pattern BIND_DETAIL = Pattern.compile("绑定诊断 · " + BIND_PORT + " · (" + BIND_STAGE
            + " · (?:未检查|已匹配|未匹配) · " + BIND_RESULT + ")");
    private static final Pattern BIND_COMPAT = Pattern.compile("绑定兼容 · " + BIND_PORT + " · (" + BIND_STAGE
            + " · " + BIND_RESULT + ")");
    private static final String EXISTING_GROUP = "系统已有 Wi-Fi 直连组，请先断开手动建立的直连并保持 Wi-Fi 开启";
    private static final String GROUP_UNKNOWN = "暂时无法确认 Wi-Fi 直连组状态，请稍后重试";
    private static final String ALL_FAILED = "六路直连接口绑定均失败，请查看直连记录";

    static boolean isDial(String text) {
        return "正在建立 CarLife 投屏通道，等待首帧".equals(text)
                || "正在绑定直连接口，建立 CarLife 通道".equals(text);
    }

    static boolean isBindingStep(String text) {
        return BIND.matcher(text).matches() || (text.startsWith("绑定")
                && (BIND_DETAIL.matcher(text).matches() || BIND_COMPAT.matcher(text).matches()));
    }

    private static final Pattern MATCH = Pattern.compile("phone protocol matchStatus=(-?[0-9]{1,6})");
    private static final Pattern CHANNELS = Pattern.compile("wireless retry failed stage=channels"
            + "(?: exceptions=([0-9]{1,4}) first=(Cmd|Video|Media|TTS|VR|Touch|other|none)"
            + " error=(timeout|unreachable|connect|permission|other|none))?");
    private static final Pattern SOCKET = Pattern.compile("(control|video) socket failed(?: (?:· )?(.+))?");
    private static final String ENGINE = "引擎 · ";
    private static final String CHANNEL = "(?:Cmd|Video|Media|TTS|VR|Touch|其他)";
    private static final String[] NAMES = {"Cmd","Video","Media","TTS","VR","Touch","其他"};
    private static final Pattern HANDSHAKE = Pattern.compile(
            "等待本轮恢复授权|本轮恢复已允许|恢复前仍有手动停止标记|已恢复本轮无线握手|恢复授权已失效"
            + "|通道已登记，等待协议应答|通道登记失败|版本请求(?:已派发|已写入控制通道|写入失败|缺少控制通道|未能派发)"
            + "|通道异常 · " + CHANNEL + " · (?:连接前|连接后) · (?:超时|拒绝|无路由|权限|套接字|读写|其他)"
            + "|通道定位 · " + CHANNEL + " · (?:创建套接字|配置套接字|构造目标|绑定接口|建立连接|整理连接信息"
            + "|读取套接字描述|写入连接记录|创建通道|安装通道|登记回调|统计结果) · (?:超时|拒绝|无路由|绑定|套接字"
            + "|中断|读写|权限|空指针|下标越界|类型转换|参数无效|状态异常|操作不支持|任务被拒绝|其他运行异常|其他)");

    private static final String BT = "蓝牙交接 · ", RADIO = "无线切换 · ";
    private static final Pattern RADIO_STEP = Pattern.compile(
            BT + "(?:近期成功手机|手动选择手机|配对已复核|配对已失效|许可不可用|车机蓝牙已关闭|已停止串口|等待手机打开无线连接)"
            + "|" + RADIO + "(?:等待热点稳定|等待关闭热点确认|已允许关闭热点|正在关闭车机热点|车机热点已关闭"
            + "|正在开启车机 Wi-Fi|车机 Wi-Fi 已就绪)");
    private static final Pattern RADIO_FAILURE = Pattern.compile(
            "直连需要 Android 7[.]0 或更高版本|无线资源正在使用，请稍后重试|请允许修改系统设置，或手动关闭热点后重试"
            + "|请手动关闭车机热点后重试|请手动开启车机 Wi-Fi 后重试|热点状态未知，请关闭热点并开启 Wi-Fi 后重试"
            + "|热点切换超时，请稍后重试|Wi-Fi 开启超时，请稍后重试|已取消关闭热点"
            + "|手机配对已失效|请先打开车机蓝牙|无法确认蓝牙配对|请先开启车机 Wi-Fi|热点切换未完成"
            + "|Wi-Fi 直连权限不足|Wi-Fi 直连系统服务异常|车机不支持本版 Wi-Fi 直连|请允许附近 Wi-Fi 设备权限"
            + "|请允许车机应用使用精确位置|请开启车机定位开关|Wi-Fi 直连系统通道已关闭|Wi-Fi 直连初始化失败"
            + "|未取得车机 P2P 设备名|车机 Wi-Fi 直连已关闭|车机 P2P 设备名已变化|车机 Wi-Fi 直连尚未就绪"
            + "|读取 Wi-Fi 直连组信息超时|车机可能已有其他 Wi-Fi 直连组|直连组内存在多个设备|直连组或接口发生变化");

    static boolean isRadioStep(String text) {
        return RADIO_STEP.matcher(text).matches() || MANUAL_RETRY.equals(text)
                || SCAN_ACCEPTED.equals(text) || SCAN_STOPPED.equals(text)
                || SCAN_RETRY.equals(text) || SCAN_REJECTED.equals(text);
    }

    static boolean isRadioFailure(String reason) {
        return EXISTING_GROUP.equals(reason) || GROUP_UNKNOWN.equals(reason) || ALL_FAILED.equals(reason)
                || RADIO_FAILURE.matcher(reason).matches();
    }

    static boolean isHandshakeStep(String text) {
        return HANDSHAKE.matcher(text).matches();
    }

    // Diagnostics.failure historically wrote either a simple class name or a
    // fixed EOF message. Never retain the exception class, message or trace.
    static String socketEvent(String text) {
        Matcher m = SOCKET.matcher(text);
        if (!m.matches()) return null;
        String raw = m.group(2);
        String category;
        if (raw == null || raw.equals("类型未记录")) category = "类型未记录";
        else if (raw.equals("EOF or stream closed") || raw.equals("EOFException") || raw.equals("流结束或关闭")) category = "流结束或关闭";
        else if (raw.equals("SocketTimeoutException") || raw.equals("超时")) category = "超时";
        else if (raw.equals("InterruptedIOException") || raw.equals("读写中断")) category = "读写中断";
        else if (raw.equals("SocketException") || raw.equals("套接字异常")) category = "套接字异常";
        else if (raw.equals("IOException") || raw.equals("读写异常")) category = "读写异常";
        else category = "其他异常";
        return m.group(1) + " socket failed · " + category;
    }

    // These legacy engine events have no round ID. LogBook associates them
    // with a direct round only during that round's active channel attempt.
    static String engineEvent(String text) {
        if (text.equals("local channels ready mode=5") || text.equals("phone info parsed")
                || text.equals("phone video size reply") || text.equals("phone sent MD_EXIT")
                || MATCH.matcher(text).matches() || CHANNELS.matcher(text).matches()) return ENGINE + text;
        String failure = socketEvent(text);
        return failure == null ? null : ENGINE + failure;
    }
    private static final String SWITCH = "切换 · ";
    private static final Pattern SWITCH_STEP = Pattern.compile(
            SWITCH + "(?:未发现直连组|直连组已释放|直连组身份不足，保留|直连组已变化，保留|退出时新成组，保留"
            + "|直连组释放重试|直连组释放未确认|直连组检查超时|已取得无线锁|等待释放无线资源|已释放无线锁|清理超时|无线资源正在使用)");

    // Shared with LogBook. Neither the raw journal nor the in-memory tail is trusted.
    static boolean isSwitchStep(String text) {
        return text.startsWith(SWITCH) && SWITCH_STEP.matcher(text).matches();
    }

    static boolean isCleanupStep(String text) {
        return isSwitchStep(text) || text.equals(BT + "已停止串口");
    }

    private String session, profile, afterOpen, capability, role, endReason;
    private int attempt, requests, seen, count, failedBindings;
    private int pendingReplies;
    private long focusLost = -1, focusReturned = -1;
    private boolean connected, checked, bindingSucceeded;
    private String precheck;
    private long precheckStart = -1, allFailedAt = -1;
    private LinkedHashMap<String,Integer> bindings;
    private boolean manualRetry, scanRetry, scanRejected, scanRecovered;
    private long firstDial = -1, answered = -1, failureTime = -1;
    private int failureNumber, priorTimeouts;
    private boolean queryTimeout;
    private final long[] retryWait = {-1, -1};
    private long attemptMs = -1, discovery = -1, group = -1, request = -1, address = -1;
    private long dial = -1, allPorts = -1, video = -1, frame = -1, end = -1;
    private long ready = -1, channelFailure = -1, protocol = -1, info = -1, controlFailure = -1;
    private String channelDetail = "", status, controlType;
    private boolean phoneExit, sizeReply, registered, registrationFailed;
    private long asked = -1, allowed = -1, versionWritten = -1;
    private final LinkedHashSet<String> restoration = new LinkedHashSet<>();
    private final LinkedHashSet<String> version = new LinkedHashSet<>();
    private String[] channelIssues;
    private final LinkedHashSet<String> bluetooth = new LinkedHashSet<>(), wireless = new LinkedHashSet<>();
    private long approveHotspot = -1, confirmedHotspot = -1, closingHotspot = -1, closedHotspot = -1;
    private long wifiStart = -1, wifiReady = -1;
    private final LinkedHashSet<String> transitions = new LinkedHashSet<>();
    private long waiting = -1, unlocked = -1;

    static String summarize(List<String> lines) {
        SessionReport report = new SessionReport();
        if (lines != null) for (String line : lines) {
            if (line == null || line.length() > 512) continue;
            Matcher event = LINE.matcher(line);
            if (!event.matches()) continue;
            if (report.session == null) report.session = event.group(1);
            if (!report.session.equals(event.group(1))) continue;
            long time = Long.parseLong(event.group(2));
            String text = event.group(3);
            // Releasing the group and the radio lock can finish after the session.
            // Preserve the original end time and ignore any later projection events.
            if (report.end >= 0 && ("本轮开始".equals(text) || time < report.end)) break;
            if (isSwitchStep(text)) {
                String step = text.substring(SWITCH.length());
                report.transitions.add(step);
                if ("等待释放无线资源".equals(step) && report.waiting < 0) report.waiting = time;
                if ("已释放无线锁".equals(step)) report.unlocked = time;
            } else if (report.end < 0 || isCleanupStep(text)) report.read(time, text);
        }
        return report.render();
    }

    private void read(long time, String text) {
        Matcher m;
        if (text.startsWith(ENGINE)) text = text.substring(ENGINE.length());
        if (text.equals("正在检查车机 Wi-Fi 直连")) {
            precheckStart = time;
        } else if (MANUAL_RETRY.equals(text)) {
            manualRetry = true;
        } else if (SCAN_RETRY.equals(text)) {
            scanRetry = true;
        } else if (SCAN_REJECTED.equals(text)) {
            scanRejected = true;
        } else if (SCAN_ACCEPTED.equals(text)) {
            if (scanRetry) scanRecovered = true;
        } else if (SCAN_STOPPED.equals(text)) {
            // Normal stop broadcasts are timeline-only. Do not infer a recovery.
            return;
        } else if (RADIO_STEP.matcher(text).matches()) {
            if (text.startsWith(BT)) bluetooth.add(text.substring(BT.length()));
            else {
                String step = text.substring(RADIO.length());
                wireless.add(step);
                if ("等待关闭热点确认".equals(step)) approveHotspot = time;
                if ("已允许关闭热点".equals(step)) confirmedHotspot = time;
                if ("正在关闭车机热点".equals(step)) closingHotspot = time;
                if ("车机热点已关闭".equals(step)) closedHotspot = time;
                if ("正在开启车机 Wi-Fi".equals(step)) wifiStart = time;
                if ("车机 Wi-Fi 已就绪".equals(step)) wifiReady = time;
            }
        } else if (isHandshakeStep(text)) {
            if ("等待本轮恢复授权".equals(text)) {
                if (asked < 0) asked = time;
            } else if ("本轮恢复已允许".equals(text)) {
                if (allowed < 0) allowed = time;
            } else if ("通道已登记，等待协议应答".equals(text)) registered = true;
            else if ("通道登记失败".equals(text)) registrationFailed = true;
            else if (text.startsWith("通道异常 · ") || text.startsWith("通道定位 · ")) {
                // Workers report in parallel. The UI callback order cannot tell
                // which failed first. Prefer the precise catch site for each lane.
                if (channelIssues == null) channelIssues = new String[NAMES.length];
                String[] parts = text.split(" · ");
                for (int i=0; i<NAMES.length; ++i) {
                    if (NAMES[i].equals(parts[1]) && (channelIssues[i] == null || "通道定位".equals(parts[0])))
                        channelIssues[i] = parts[0] + " · " + parts[2] + " · " + parts[3];
                }
            } else if (text.startsWith("版本请求")) {
                version.add(text);
                if ("版本请求已写入控制通道".equals(text) && versionWritten < 0) versionWritten = time;
            } else restoration.add(text);
        } else if ("local channels ready mode=5".equals(text) && ready < 0) {
            ready = time;
        } else if ((m = CHANNELS.matcher(text)).matches() && channelFailure < 0) {
            channelFailure = time;
            if (m.group(1) != null) {
                channelDetail = "，异常 " + m.group(1) + " 次";
                if (!"none".equals(m.group(2))) channelDetail += "，首个 " + m.group(2) + "（" + m.group(3) + "）";
            }
        } else if ((m = MATCH.matcher(text)).matches() && protocol < 0) {
            protocol = time;
            status = m.group(1);
        } else if ("phone info parsed".equals(text) && info < 0) {
            info = time;
        } else if ("phone video size reply".equals(text)) {
            sizeReply = true;
        } else if ("phone sent MD_EXIT".equals(text)) {
            phoneExit = true;
        } else if (text.startsWith("control socket failed") && controlFailure < 0) {
            String failure = socketEvent(text);
            if (failure != null) {
                controlFailure = time;
                controlType = failure.substring("control socket failed · ".length());
            }
        } else if (text.equals("Wi-Fi 直连预检通过，已取得车机名称")) {
            checked = true;
        } else if ((m = OLD_TRY.matcher(text)).matches()) {
            dialing(time, "标准 SPP", Integer.parseInt(m.group(1)));
        } else if (text.equals("蓝牙已连接，等待手机查询能力")) {
            profile = "标准 SPP";
            connected = true;
        } else if ((m = TRY.matcher(text)).matches()) {
            dialing(time, m.group(1), Integer.parseInt(m.group(2)));
        } else if ((m = OPEN.matcher(text)).matches()) {
            if (!m.group(1).equals(profile) || afterOpen != null) attempt = 0;
            profile = m.group(1);
            connected = true;
            afterOpen = null;
            attemptMs = Long.parseLong(m.group(2));
        } else if ((m = FAIL.matcher(text)).matches()) {
            int number = Integer.parseInt(m.group(2));
            if (number > failureNumber) {
                failureTime = time;
                failureNumber = number;
                queryTimeout = "9 秒未收到 CarLife 能力查询".equals(m.group(4));
            }
            // A later failure uses the whole attempt duration, including negotiation.
            // Keep the measured RFCOMM opening time only for that same attempt.
            connected = connected && m.group(1).equals(profile) && (attempt == 0 || attempt == number);
            profile = m.group(1);
            attempt = number;
            if (connected) {
                String reason = m.group(4);
                if (reason.equals("9 秒未收到 CarLife 能力查询")) afterOpen = "手机能力查询超时（9 秒）";
                else if (reason.startsWith("读取串口 · ")) afterOpen = "接通后串口读取失败";
                else afterOpen = "接通后蓝牙协商中断";
            } else {
                afterOpen = null;
                attemptMs = Long.parseLong(m.group(3));
            }
        } else if ((m = INFO.matcher(text)).matches() && answered < 0) {
            answered = time;
            capability = "无线能力 " + m.group(1) + "，通告 " + ("1".equals(m.group(2)) ? "5" : "2.4") + " GHz";
        } else if (text.equals("等待手机发起 Wi-Fi 直连，第 1 次发现") && discovery < 0) {
            discovery = time;
        } else if ((m = GROUP.matcher(text)).matches() && group < 0) {
            group = time;
            role = "车机为" + m.group(1);
            if (m.group(2) != null) role += "，实际 " + m.group(2) + " MHz";
        } else if ((m = ASK.matcher(text)).matches()) {
            requests = Math.max(requests, Integer.parseInt(m.group(1)));
            if ("1".equals(m.group(1)) && request < 0) request = time;
        } else if (text.equals("手机地址暂为空") && request >= 0 && address < 0) {
            ++pendingReplies;
        } else if (text.equals("等待系统确认窗口关闭") && focusLost < 0) {
            focusLost=time;
        } else if (text.equals("直连窗口已恢复") && focusReturned < 0) {
            focusReturned=time;
        } else if (text.equals("手机地址已通过直连接口校验") && address < 0) {
            address = time;
        } else if (isDial(text) && dial < 0) {
            dial = time;
        } else if ((m = BIND.matcher(text)).matches()) {
            bindingFailed(bit(m.group(1)), time);
        } else if (text.startsWith("绑定") &&
                ((m = BIND_DETAIL.matcher(text)).matches() || (m = BIND_COMPAT.matcher(text)).matches())) {
            // A compatibility attempt is not the outcome. One successful sample
            // never implies success or failure for any of the other five ports.
            boolean fallback = text.startsWith("绑定兼容");
            int port = bit(m.group(1));
            String key = (fallback ? "绑定兼容 · " : "绑定诊断 · ") + m.group(2);
            if (bindings == null) bindings = new LinkedHashMap<>();
            Integer mask = bindings.get(key);
            bindings.put(key, (mask == null ? 0 : mask) | port);
            if (!fallback) {
                if (text.endsWith("成功")) bindingSucceeded = true;
                else bindingFailed(port, time);
            }
        } else if ((m = TCP.matcher(text)).matches()) {
            int port = bit(m.group(1));
            if (port == 0) return;
            seen |= port;
            // A truncated history can still contain the original cumulative counter.
            count = Math.max(Integer.bitCount(seen), Math.max(count, Integer.parseInt(m.group(3))));
            if (count == 6 && allPorts < 0 && !"重连".equals(m.group(2))) allPorts = time;
        } else if (text.equals("收到视频尺寸，等待首帧") && video < 0) {
            video = time;
        } else if (text.equals("首帧已提交显示") && frame < 0) {
            frame = time;
        } else if (text.equals("本轮结束") || text.startsWith("本轮结束 · ") || text.startsWith("停止 · ")) {
            end = time;
            endReason = reason(text);
        }
    }

    private void dialing(long time, String label, int number) {
        // No estimate from a scheduled timer. Count only complete, consecutive
        // failure -> dial pairs, at most once, even when the RAM tail overlaps.
        if (number == 1 && firstDial < 0) firstDial = time;
        if (number > 1 && number == failureNumber + 1 && failureTime >= 0
                && time >= failureTime && retryWait[number-2] < 0 && answered < 0) {
            retryWait[number-2] = time - failureTime;
            if (queryTimeout) priorTimeouts++;
        }
        profile = label;
        attempt = number;
        connected = false;
        afterOpen = null;
        attemptMs = -1;
    }

    private void appendBluetoothTiming(StringBuilder out) {
        boolean complete = firstDial >= 0 && answered >= firstDial;
        if (complete) out.append("蓝牙首拨至能力应答 ").append(duration(answered-firstDial));
        long a = retryWait[0], b = retryWait[1];
        boolean waited = a >= 0 || b >= 0;
        if (waited) {
            if (complete) out.append("，");
            out.append("已记录重试等待 ").append(duration(Math.max(0,a)+Math.max(0,b)));
            if (a >= 0 && b >= 0) out.append("（").append(duration(a)).append(" + ").append(duration(b)).append("）");
        }
        if (priorTimeouts > 0) out.append("，此前有 ").append(priorTimeouts).append(" 次等待能力查询超时（9 秒）");
        if (complete || waited) out.append('\n');
    }

    private void bindingFailed(int bit, long time) {
        failedBindings |= bit;
        if (allFailedAt < 0 && Integer.bitCount(failedBindings) == PORTS.length) allFailedAt = time;
    }

    private String reason(String text) {
        if (text.equals("停止 · " + EXISTING_GROUP)) precheck = "系统已有直连组";
        else if (text.equals("停止 · " + GROUP_UNKNOWN)) precheck = "直连组状态未确认";
        else if (text.equals("停止 · 车机可能已有其他 Wi-Fi 直连组")) precheck = "旧版未区分已有组与状态未确认";
        if (text.equals("本轮结束 · 手动停止")) return "主动结束，手动停止";
        if (text.equals("本轮结束 · 切换或取消")) return "已结束，切换或取消";
        if (text.equals("本轮结束 · 取消恢复")) return "已结束，取消恢复";
        if (text.equals("本轮结束 · 切换模式")) return "已结束，切换模式";
        if (text.equals("本轮结束 · 宿主退出")) return "已结束，宿主退出";
        if (text.equals("本轮结束 · 投屏通道断开") || text.equals("停止 · 投屏通道已断开")) return "中断，投屏通道断开";
        if (text.startsWith("本轮结束")) return "已结束，原因未记录";
        if (text.equals("停止 · Wi-Fi 直连已断开")) return "中断，Wi-Fi 直连断开";
        if (text.startsWith("停止 · ") && isRadioFailure(text.substring("停止 · ".length())))
            return "停止，" + text.substring("停止 · ".length());
        if (text.equals("停止 · 恢复授权已失效")) return "停止，恢复授权已失效";
        if (text.startsWith("停止 · 手机未接通 SPP")) return "停止，手机未接通 SPP";
        if (text.startsWith("停止 · 未完成蓝牙协商")) return "停止，蓝牙协商未完成";
        if (text.startsWith("停止 · 手机未查询车机直连名称")) return "停止，未收到目标查询";
        if (text.startsWith("停止 · 直连成组超时")) return "停止，直连成组超时";
        if (text.startsWith("停止 · 未收到可用的直连地址")) return "停止，未取得有效手机地址";
        if (text.equals("停止 · 投屏通道建立超时")) return "停止，投屏通道建立超时";
        if (text.equals("停止 · 已收到视频尺寸，等待首帧超时")) return "停止，等待首帧超时";
        return frame >= 0 ? "投屏中断" : "连接已停止";
    }

    private static int bit(String port) {
        int number = Integer.parseInt(port);
        for (int i = 0; i < PORTS.length; i++) if (PORTS[i] == number) return 1 << i;
        return 0;
    }

    private static String ports(int mask) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < PORTS.length; i++) if ((mask & (1 << i)) != 0) {
            if (s.length() != 0) s.append("、");
            s.append(PORTS[i]);
        }
        return s.toString();
    }

    private static String duration(long ms) {
        if (ms < 1000) return ms + " ms";
        String fraction = Long.toString(1000 + ms % 1000).substring(1);
        return (ms >= 60000 ? ms / 60000 + " 分 " : "") + (ms / 1000 % 60) + "." + fraction + " 秒";
    }

    private static String interval(String label, long from, long to) {
        return from >= 0 && to >= from ? "，" + label + duration(to - from) : "";
    }

    private static void steps(StringBuilder out, String title, LinkedHashSet<String> steps) {
        out.append(title);
        for (String step : steps) out.append(step).append("、");
        out.setLength(out.length() - 1);
    }

    private void appendChannelIssues(StringBuilder out) {
        if (channelIssues == null) return;
        LinkedHashSet<String> groups = new LinkedHashSet<>();
        for (String issue : channelIssues) if (issue != null) groups.add(issue);
        for (String issue : groups) {
            StringBuilder names = new StringBuilder();
            int total = 0;
            for (int i=0; i<channelIssues.length; ++i) if (issue.equals(channelIssues[i])) {
                if (total++ != 0) names.append("、");
                names.append(NAMES[i]);
            }
            out.append(issue).append("，").append(total).append(" 路（").append(names).append("）\n");
        }
    }

    private String render() {
        StringBuilder out = new StringBuilder();
        if (manualRetry) out.append(MANUAL_RETRY).append('\n');
        if (!bluetooth.isEmpty()) {
            steps(out, BT, bluetooth);
            out.append('\n');
        }
        if (!wireless.isEmpty()) {
            steps(out, RADIO, wireless);
            out.append(interval("等待确认 ", approveHotspot, confirmedHotspot))
                    .append(interval("关闭热点 ", closingHotspot, closedHotspot))
                    .append(interval("开启 Wi-Fi ", wifiStart, wifiReady)).append('\n');
        }
        if (precheck != null) out.append("预检 · ").append(precheck)
                .append(interval("检查至停止 ", precheckStart, end)).append('\n');
        if (profile != null) {
            out.append(profile);
            if (attempt > 0) out.append(" 第 ").append(attempt).append(" 次");
            out.append(connected ? "接通" : attemptMs >= 0 ? "未完成" : "尝试");
            if (attemptMs >= 0) out.append("，耗时 ").append(duration(attemptMs));
            out.append('\n');
            if (afterOpen != null) out.append(afterOpen).append('\n');
        } else if (checked) out.append("Wi-Fi 直连预检通过\n");
        appendBluetoothTiming(out);
        if (capability != null) out.append(capability).append('\n');
        if (scanRetry) out.append(SCAN_RETRY).append('\n');
        if (scanRejected) out.append(SCAN_REJECTED).append('\n');
        else if (scanRecovered) out.append("发现恢复已受理\n");
        if (group >= 0) out.append(role).append(interval("发现至成组 ", discovery, group)).append('\n');
        else if (discovery >= 0 && requests == 0 && address < 0) out.append("已开始发现，未记录成组\n");
        if (requests > 0 || address >= 0) {
            if (requests > 0) out.append("手机地址查询 ").append(requests).append(" 次，");
            out.append(address >= 0 ? "校验通过" : "未记录校验通过");
            out.append(interval("耗时 ", request, address));
            if (pendingReplies > 0) out.append("，空地址回复 ").append(pendingReplies).append(" 次");
            out.append('\n');
        }
        if (focusLost >= 0) {
            out.append("等待系统确认窗口关闭");
            if (focusReturned < 0) out.append("，未记录焦点恢复");
            else out.append(interval("耗时 ", focusLost, focusReturned));
            out.append('\n');
        }
        if (allowed >= 0) out.append("本轮恢复已允许").append(interval("等待授权 ", asked, allowed)).append('\n');
        else if (asked >= 0) out.append("等待本轮恢复授权，未记录允许\n");
        for (String step : restoration) out.append(step).append('\n');
        if (dial >= 0 || count > 0 || failedBindings != 0) {
            out.append("TCP ").append(count).append("/6");
            if (count == 0 && channelIssues != null) out.append("（未记录成功登记）");
            else if (count == 6) out.append("（仅端口计数）").append(interval("计齐耗时 ", dial, allPorts));
            else if (Integer.bitCount(seen) == count) out.append("，未见端口 ").append(ports(~seen));
            else out.append("，端口记录不全");
            if (failedBindings != 0) out.append("，绑定失败 ").append(ports(failedBindings));
            out.append('\n');
        }
        if (bindings != null) for (Map.Entry<String,Integer> entry : bindings.entrySet()) {
            String key = entry.getKey();
            int mask = entry.getValue();
            out.append(key);
            if (key.endsWith("成功")) out.append("（记录端口 ");
            else out.append("，").append(Integer.bitCount(mask)).append(" 路（");
            out.append(ports(mask)).append("）\n");
        }
        // Legacy sessions often waited for the projection timeout despite six
        // bind failures. Preserve the actual stop reason for both generations.
        boolean allFailed = allFailedAt >= 0 && !bindingSucceeded && count == 0 && ready < 0 && !registered;
        String timing = allFailed ? interval("绑定至六路失败 ", dial, allFailedAt) : "";
        boolean bindingStop = ("停止，" + ALL_FAILED).equals(endReason);
        if (allFailed && !bindingStop) out.append("六路直连接口绑定均失败").append(timing).append('\n');
        appendChannelIssues(out);
        if (registrationFailed) out.append("通道登记失败\n");
        if (registered && ready < 0) out.append("通道已登记\n");
        if (channelFailure >= 0) {
            out.append("引擎通道建立失败").append(channelDetail)
                    .append(interval("建通道至失败 ", dial, channelFailure)).append('\n');
        }
        if (ready >= 0) {
            out.append("本地通道已就绪").append(interval("建通道至就绪 ", dial, ready)).append('\n');
        } else if ((count == 6 || registered) && channelFailure < 0) out.append("未记录本地通道就绪\n");
        for (String step : version) out.append(step).append('\n');
        if (protocol >= 0) {
            out.append("手机协议应答 matchStatus=").append(status)
                    .append(versionWritten >= 0 && versionWritten <= protocol ? interval("写入至应答 ", versionWritten, protocol)
                            : interval("就绪至应答 ", ready, protocol)).append('\n');
        } else if (ready >= 0 || controlFailure >= 0 || registered || versionWritten >= 0) out.append("未记录手机协议应答\n");
        if (info >= 0) out.append("已解析手机信息\n");
        if (controlFailure >= 0) {
            out.append("控制通道读取失败（").append(controlType).append("）")
                    .append(ready >= 0 ? interval("就绪至失败 ", ready, controlFailure)
                            : interval("建通道至失败 ", dial, controlFailure)).append('\n');
        }
        if (phoneExit) out.append("手机发送 MD_EXIT\n");
        if (frame >= 0) {
            out.append("首帧提交总用时 ").append(duration(frame));
            out.append(interval("视频尺寸至首帧 ", video, frame)).append('\n');
        } else if (video >= 0 || sizeReply) out.append("已收到视频尺寸，未记录首帧\n");
        else if (channelFailure < 0 && (count == 6 || ready >= 0 || protocol >= 0)) out.append("未记录视频尺寸或首帧\n");
        if (!transitions.isEmpty()) {
            steps(out, SWITCH, transitions);
            out.append(interval("等待释放至解锁 ", waiting, unlocked)).append('\n');
        }
        if (endReason != null) out.append(endReason).append(bindingStop ? timing : interval("首帧后 ", frame, end));
        else if (out.length() > 0) out.append("未记录结束");
        else return session == null ? "暂无直连记录" : "记录不完整，未记录结束";
        return out.toString();
    }
}
