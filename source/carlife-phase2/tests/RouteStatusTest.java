package com.carmore.carlife;

import com.carmore.carlife.RouteStatus.Port;
import com.carmore.carlife.RouteStatus.Track;

public final class RouteStatusTest {
    private static final Port MUSIC = new Port(true, 3);
    private static final Port NAV = new Port(false, 12);
    private static final Track MEDIA = new Track(3, 1);
    private static final Track GUIDE = new Track(3, 12);
    private static int checks;

    private static void check(String text, String fragment, boolean expected) {
        ++checks;
        if (text.contains(fragment) != expected) throw new AssertionError(fragment + " / " + text);
    }

    private static String summary(int current, int wanted, int cached, int tts, Track a, Track b) {
        return new RouteStatus(current, wanted, cached, tts, MUSIC, NAV, a, b).format(0);
    }

    public static void main(String[] args) {
        // An old singleton can survive disconnection and the next protocol handshake.
        for (int current : new int[]{-1, 0}) {
            String s = summary(current, 2, 3, 5, MEDIA, GUIDE);
            check(s, "设置双轨", true);
            check(s, "当前双轨", false);
            check(s, "已建", false);
            check(s, "无需重连", false);
            check(s, "重启", false);
            check(s, current == -1 ? "未连接" : "未确认", true);
        }
        String single = summary(1, 2, -1, 3, MEDIA, null);
        check(single, "当前单轨", true);
        check(single, "需重连", true);
        check(single, "共用", true);
        check(single, "导航已建", false);
        check(single, "重启", false);
        String dual = summary(2, 2, 3, 3, MEDIA, GUIDE);
        check(dual, "当前双轨", true);
        check(dual, "轨数无需重连", true);
        check(dual, "媒体轨　音乐（流3）", true);
        check(dual, "导航轨　导航播报（用途12）", true);
        check(dual, "已出声", false);
        check(dual, "与设置不同", false);
        check(summary(2, 2, 3, 3, null, null), "导航轨　未确认", true);
        check(summary(2, 2, 3, 3, MEDIA, new Track(3, -1)), "导航轨　导航播报（用途12）", false);
        check(summary(2, 2, 3, 3, MEDIA, new Track(3, -1)), "用途未确认", true);
        check(summary(2, 2, 3, 3, MEDIA, MEDIA), "与设置不同", true);
        check(summary(2, 2, 3, 3, new Track(0, 1), GUIDE), "与设置不同", true);
        check(summary(2, 2, 3, 3, new Track(0, 1), GUIDE), "媒体轨　通话（流0）", true);
        check(summary(2, 1, 3, 5, MEDIA, null), "切换轨数需重连", true);
        check(summary(2, 2, 3, 5, MEDIA, null), "切换导航模式需重连", true);
        check(summary(2, 2, 5, 3, MEDIA, null), "切换导航模式需重连", true);
        check(summary(2, 2, 5, 0, MEDIA, null), "重启应用", true);
        check(summary(2, 2, 0, 0, MEDIA, null), "重启应用", false);
        check(summary(2, 9, 0, 0, MEDIA, null), "轨数无需重连", false);
        check(single, "音乐（流3）", true);
        check(single, "媒体（用途1）", true);
        check(summary(2, 2, 3, 3, new Track(31, 1), new Track(3, 32)), "未知（流31）", true);
        check(summary(2, 2, 3, 3, new Track(31, 1), new Track(3, 32)), "未知（用途32）", true);
        check(summary(2, 2, 3, 3, new Track(1, 1), new Track(3, 3)), "系统（流1）", true);
        check(summary(2, 2, 3, 3, new Track(1, 1), new Track(3, 3)), "拨号音（用途3）", true);
        check(summary(2, 2, 3, 3, MEDIA, new Track(3, 0)), "未知（用途0）", true);
        RouteStatus detail = new RouteStatus(2, 1, 5, 1, MUSIC, NAV, MEDIA, GUIDE);
        check(detail.format(1), "切换轨数需重连", true);
        check(detail.format(2), "重启应用", true);
        check(detail.format(2), "导航轨　导航播报（用途12）", true);
        check(new RouteStatus(1, 1, -1, 5, MUSIC, NAV, MEDIA, null).format(2), "单轨", true);
        System.out.println("RouteStatus: " + checks + " checks passed");
    }
}
