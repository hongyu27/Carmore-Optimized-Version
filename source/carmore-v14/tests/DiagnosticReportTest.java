// SPDX-License-Identifier: GPL-3.0-only
package com.carmore.p1;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.RejectedExecutionException;

/** Pure Java checks for privacy, worker stage labels and radio summaries. */
public final class DiagnosticReportTest {
    private static String summary(String... events) {
        List<String> lines = new ArrayList<>();
        for (String event : events) lines.add("V1.4 #6 +" + event);
        return SessionReport.summarize(lines);
    }
    private static void has(String text, String... terms) {
        for (String term : terms) if (!text.contains(term)) throw new AssertionError(term);
    }
    private static void timing133() {
        String report=summary("5ms 手动重试 · 沿用本次所选手机","10ms 连接百度 SPP+，第 1/3 次",
                "50ms 百度 SPP+ 已连接，耗时 39ms，等待手机查询能力","4050ms 蓝牙交接 · 等待手机打开无线连接",
                "9050ms 百度 SPP+ 第 1 次，9040ms，9 秒未收到 CarLife 能力查询","9052ms 2 秒后尝试标准 SPP",
                "11063ms 连接标准 SPP，第 2/3 次","11064ms 连接标准 SPP，第 2/3 次",
                "11103ms 标准 SPP 已连接，耗时 40ms，等待手机查询能力",
                "11110ms 已应答无线能力 3，频段 1，等待目标查询","11120ms 已应答无线能力 3，频段 1，等待目标查询",
                "11130ms 等待手机发起 Wi-Fi 直连，第 1 次发现","11135ms 系统已受理直连发现",
                "12130ms 系统已停止直连发现，等待成组","13130ms 直连发现已停止，尝试恢复一次",
                "13135ms 系统已受理直连发现","13330ms 直连已成组，车机为组主，接口 p2p0，5220 MHz");
        has(report,"手动重试 · 沿用本次所选手机","蓝牙交接 · 等待手机打开无线连接",
                "标准 SPP 第 2 次接通，耗时 40 ms","蓝牙首拨至能力应答 11.100 秒","重试等待 2.013 秒",
                "此前有 1 次等待能力查询超时（9 秒）","直连发现已停止，尝试恢复一次","发现恢复已受理","发现至成组 2.200 秒");
        assert !report.contains("未受理");
        report=summary("0ms 连接标准 SPP，第 1/3 次","100ms 标准 SPP 第 1 次，100ms，RFCOMM 连接 · 超时",
                "110ms 2 秒后尝试百度 SPP+","810ms 本轮结束 · 手动停止");
        assert !report.contains("首拨至能力应答") && !report.contains("重试等待");
        report=summary("150ms 连接百度 SPP+，第 2/3 次","160ms 已应答无线能力 3，频段 0，等待目标查询",
                "165ms 系统已受理直连发现","166ms 系统已停止直连发现，等待成组");
        assert !report.contains("首拨至能力应答") && !report.contains("重试等待") && !report.contains("恢复");
        report=summary("0ms 连接标准 SPP，第 1/3 次","100ms 标准 SPP 第 1 次，100ms，RFCOMM 连接 · 超时",
                "110ms 2 秒后尝试百度 SPP+","8000ms 连接标准 SPP，第 3/3 次",
                "8600ms 已应答无线能力 3，频段 0，等待目标查询");
        has(report,"蓝牙首拨至能力应答 8.600 秒");
        assert !report.contains("重试等待");
        report=summary("3ms 连接已配对手机的蓝牙 SPP，第 1 次","503ms 蓝牙已连接，等待手机查询能力",
                "803ms 已应答无线能力 2，频段 0，等待目标查询");
        has(report,"蓝牙首拨至能力应答 800 ms");
        assert !report.contains("重试等待");
        System.out.println("PASS 133 Bluetooth first dial, retry intervals, query timeouts, cancellation, missing history and discovery recovery");
    }
    public static void main(String[] args) {
        timing133();
        String pending=summary("0ms 已成组，正在获取手机地址，第 1 次","40ms 手机地址暂为空",
                "1000ms 已成组，正在获取手机地址，第 2 次","1010ms 手机地址已通过直连接口校验",
                "1011ms 等待系统确认窗口关闭","1211ms 直连窗口已恢复","1212ms 手机地址暂为空");
        has(pending,"手机地址查询 2 次","空地址回复 1 次","耗时 200 ms");
        has(summary("22ms 等待系统确认窗口关闭","1222ms 系统确认后窗口未恢复，已取消直连"),
                "未记录焦点恢复");
        Exception[] errors = {
            new SocketTimeoutException(),new ConnectException(),new NoRouteToHostException(),
            new BindException(),new SocketException(),new InterruptedIOException(),new InterruptedException(),
            new IOException(),new SecurityException(),new NullPointerException(),new IndexOutOfBoundsException(),
            new ClassCastException(),new IllegalArgumentException(),new IllegalStateException(),
            new UnsupportedOperationException(),new RejectedExecutionException(),new RuntimeException(),
            new Exception() {
                @Override public String getMessage() { throw new AssertionError("message"); }
                @Override public StackTraceElement[] getStackTrace() { throw new AssertionError("stack"); }
                @Override public String toString() { throw new AssertionError("trace"); }
            }
        };
        String[] types = {"超时","拒绝","无路由","绑定","套接字","中断","中断","读写","权限","空指针",
                "下标越界","类型转换","参数无效","状态异常","操作不支持","任务被拒绝","其他运行异常","其他"};
        for (int step=1;step<=12;++step) for (int i=0;i<errors.length;++i) {
            String line=Stage131.detail("Cmd",errors[i],step);
            assert line.endsWith(" · "+types[i]) && SessionReport.isHandshakeStep(line);
            assert !line.contains("Exception");
        }
        assert Stage131.detail("Cmd",errors[0],0)==null && Stage131.detail("Cmd",errors[0],13)==null;
        String hidden=Stage131.detail("PRIVATE_NAME",new IOException("192.0.2.1"),7);
        assert hidden.equals("通道定位 · 其他 · 读取套接字描述 · 读写");
        String[] channels={"Touch","Video","Cmd","VR","Media","TTS"};
        List<String> all=new ArrayList<>();
        all.add("0ms 正在建立 CarLife 投屏通道，等待首帧");
        for(String channel:channels) {
            all.add("50ms 通道异常 · "+channel+" · 连接后 · 其他");
            all.add("51ms "+Stage131.detail(channel,new NullPointerException("PRIVATE_NAME"),10));
        }
        all.add("52ms 引擎 · wireless retry failed stage=channels exceptions=6 first=Cmd error=other");
        all.add("55ms 停止 · 投屏通道已断开");
        String report=summary(all.toArray(new String[0]));
        has(report,"TCP 0/6（未记录成功登记）","通道定位 · 安装通道 · 空指针，6 路（Cmd、Video、Media、TTS、VR、Touch）",
                "引擎通道建立失败，异常 6 次，首个 Cmd","中断，投屏通道断开");
        for(String forbidden:new String[]{"首个通道异常","连接后 · 其他","PRIVATE_NAME","本地通道已就绪"})
            assert !report.contains(forbidden);
        String mixed=summary("1ms 通道异常 · Touch · 连接后 · 其他",
                "1ms 通道定位 · Cmd · 安装通道 · 参数无效","2ms 通道异常 · Cmd · 连接后 · 其他",
                "3ms 通道定位 · Media · 安装通道 · 权限 PRIVATE_NAME");
        has(mixed,"连接后 · 其他，1 路（Touch）","安装通道 · 参数无效，1 路（Cmd）");
        assert !mixed.contains("PRIVATE_NAME") && !mixed.contains("Media");
        report=summary("2ms 蓝牙交接 · 近期成功手机","4ms 无线切换 · 等待热点稳定",
                "5ms 无线切换 · 等待关闭热点确认","305ms 无线切换 · 已允许关闭热点",
                "306ms 无线切换 · 正在关闭车机热点","706ms 无线切换 · 车机热点已关闭",
                "707ms 无线切换 · 正在开启车机 Wi-Fi","1507ms 无线切换 · 车机 Wi-Fi 已就绪",
                "1509ms 蓝牙交接 · 配对已复核","1520ms 本轮结束 · 手动停止","1530ms 蓝牙交接 · 已停止串口");
        has(report,"近期成功手机、配对已复核、已停止串口","等待确认 300 ms","关闭热点 400 ms","开启 Wi-Fi 800 ms","主动结束，手动停止");
        for (String reason:new String[]{"请先开启车机 Wi-Fi","直连需要 Android 7.0 或更高版本","无线资源正在使用，请稍后重试",
                "请允许修改系统设置，或手动关闭热点后重试","请手动关闭车机热点后重试","请手动开启车机 Wi-Fi 后重试",
                "热点状态未知，请关闭热点并开启 Wi-Fi 后重试","热点切换超时，请稍后重试","Wi-Fi 开启超时，请稍后重试",
                "已取消关闭热点","手机配对已失效","请先打开车机蓝牙","无法确认蓝牙配对"}) {
            has(summary("5ms 停止 · "+reason),"停止，"+reason);
            assert !summary("5ms 停止 · "+reason+" PRIVATE_NAME").contains("PRIVATE_NAME");
        }
        String[] six={"7240","8240","9240","9241","9242","9340"};
        List<String> binding=new ArrayList<>();
        binding.add("25ms 正在绑定直连接口，建立 CarLife 通道");
        for (String port:six) {
            binding.add("39ms 绑定诊断 · "+port+" · 接口枚举 · 未匹配 · EACCES");
            binding.add("40ms 直连接口绑定失败，端口 "+port);
        }
        binding.add("42ms 停止 · 六路直连接口绑定均失败，请查看直连记录");
        String bindReport=summary(binding.toArray(new String[0]));
        has(bindReport,"TCP 0/6","绑定诊断 · 接口枚举 · 未匹配 · EACCES，6 路（7240、8240、9240、9241、9242、9340）",
                "停止，六路直连接口绑定均失败","绑定至六路失败 14 ms");
        assert !bindReport.contains("通道建立超时");
        String fallback=summary("4ms 正在绑定直连接口，建立 CarLife 通道",
                "5ms 绑定兼容 · 7240 · 网络绑定 · ENODEV",
                "6ms 绑定诊断 · 7240 · 绑定完成 · 已匹配 · 兼容成功",
                "7ms TCP 7240 已登记 · 1/6","8ms 引擎 · local channels ready mode=5");
        has(fallback,"绑定兼容 · 网络绑定 · ENODEV","绑定完成 · 已匹配 · 兼容成功","TCP 1/6","建通道至就绪 4 ms");
        assert !fallback.contains("绑定失败");
        String duplicate=summary("3ms 绑定诊断 · 7240 · 网络绑定 · 已匹配 · EINVAL",
                "3ms 绑定诊断 · 7240 · 网络绑定 · 已匹配 · EINVAL",
                "4ms 绑定诊断 · 8240 · 本地绑定 · 已匹配 · EADDRINUSE",
                "4ms 绑定诊断 · 9240 · 网络绑定 · 未检查 · 权限 PRIVATE_NAME");
        has(duplicate,"网络绑定 · 已匹配 · EINVAL，1 路（7240）","本地绑定 · 已匹配 · EADDRINUSE，1 路（8240）");
        assert !duplicate.contains("六路直连接口绑定均失败") && !duplicate.contains("PRIVATE_NAME");
        for (String failure:new String[]{"系统已有 Wi-Fi 直连组，请先断开手动建立的直连并保持 Wi-Fi 开启",
                "暂时无法确认 Wi-Fi 直连组状态，请稍后重试","六路直连接口绑定均失败，请查看直连记录"}) {
            String note=summary("99ms 停止 · "+failure);
            has(note,"停止，"+failure);
            assert !summary("99ms 停止 · "+failure+" PRIVATE_NAME").contains("PRIVATE_NAME");
        }
        System.out.println("PASS 132 precheck reasons, binding diagnostics, grouped ports, fallback and time anchors");
        System.out.println("PASS 12 worker stages x 18 failures, radio timing, Bluetooth handoff and private data");
    }
}
