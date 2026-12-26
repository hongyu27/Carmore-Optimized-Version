// SPDX-License-Identifier: GPL-3.0-only
package com.carmore.p1;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.BindException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.util.concurrent.RejectedExecutionException;

/** Pure, bounded classification at the s00.run catch site, without retaining a Throwable. */
final class Stage131 {
    private Stage131() {}

    // The stage comes from a local register in each invocation. See scripts/stage131.py.
    private static final String[] STEPS = {
        null, "创建套接字", "配置套接字", "构造目标", "绑定接口", "建立连接", "整理连接信息",
        "读取套接字描述", "写入连接记录", "创建通道", "安装通道", "登记回调", "统计结果"
    };

    static String detail(String channel, Exception error, int step) {
        if (step <= 0 || step >= STEPS.length) return null;
        String name = "Cmd".equals(channel) || "Video".equals(channel) || "Media".equals(channel)
                || "TTS".equals(channel) || "VR".equals(channel) || "Touch".equals(channel) ? channel : "其他";
        return "通道定位 · " + name + " · " + STEPS[step] + " · " + category(error);
    }

    private static String category(Exception e) {
        if (e instanceof SocketTimeoutException) return "超时";
        if (e instanceof ConnectException) return "拒绝";
        if (e instanceof NoRouteToHostException) return "无路由";
        if (e instanceof BindException) return "绑定";
        if (e instanceof SocketException) return "套接字";
        if (e instanceof InterruptedIOException || e instanceof InterruptedException) return "中断";
        if (e instanceof IOException) return "读写";
        if (e instanceof SecurityException) return "权限";
        if (e instanceof NullPointerException) return "空指针";
        if (e instanceof IndexOutOfBoundsException) return "下标越界";
        if (e instanceof ClassCastException) return "类型转换";
        if (e instanceof IllegalArgumentException) return "参数无效";
        if (e instanceof IllegalStateException) return "状态异常";
        if (e instanceof UnsupportedOperationException) return "操作不支持";
        if (e instanceof RejectedExecutionException) return "任务被拒绝";
        if (e instanceof RuntimeException) return "其他运行异常";
        return "其他";
    }
}
