package com.carmore.p1;

import java.util.concurrent.atomic.AtomicLong;

/** An old dialog must never revive a session after a switch or a new selection.
 * Only an epoch is shared. No activity, address, permission or route is cached. */
final class Spp133 {
    private static final AtomicLong epoch = new AtomicLong();
    private final long ticket = epoch.incrementAndGet();
    static void invalidate() { epoch.incrementAndGet(); }
    boolean current() { return ticket == epoch.get(); }
    boolean consume() { return epoch.compareAndSet(ticket, ticket+1); }

    static boolean transientFailure(String reason) {
        return reason != null && (reason.startsWith("未完成蓝牙协商，")
                || reason.equals("手机未查询车机直连名称")
                || reason.startsWith("直连成组超时，")
                || reason.startsWith("未收到可用的直连地址，"));
    }
    static String guidance(String stage) {
        if (stage.startsWith("等待手机发起 Wi-Fi 直连") || stage.startsWith("系统已受理直连发现")
                || stage.startsWith("系统已停止直连发现") || stage.startsWith("直连发现已停止")
                || stage.startsWith("直连发现恢复未受理"))
            return stage+"\n请在手机上确认直连邀请。保持 Wi-Fi 开启，无需提前手动直连。";
        return stage;
    }
}
