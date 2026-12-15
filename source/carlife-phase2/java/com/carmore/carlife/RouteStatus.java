package com.carmore.carlife;

/** Settings snapshot. The player mode, allocated Android tracks and the user's choices are independent. */
public final class RouteStatus {
    // Android's public stream and usage numbers are different namespaces.
    private static final String[] STREAMS = {
        "通话", "系统", "铃声", "音乐", "闹钟", "通知", null, null, "拨号音", null, "无障碍"
    };
    private static final String[] USAGES = {
        null, "媒体", "通话", "拨号音", "闹钟", "通知", "铃声", "通信请求",
        "即时消息", "延迟消息", "事件提醒", "无障碍", "导航播报", "系统提示音", "游戏", null, "语音助手"
    };

    private static String channel(boolean legacy, int value) {
        String[] names = legacy ? STREAMS : USAGES;
        String name = value >= 0 && value < names.length ? names[value] : null;
        return (name == null ? "未知" : name) + (legacy ? "（流" : "（用途") + value + "）";
    }

    public static final class Port {
        final boolean legacy;
        final int id;

        public Port(boolean legacy, int id) {
            this.legacy = legacy;
            this.id = id;
        }

        int read(Track track) {
            if (track == null) return -1;
            return legacy ? track.stream : track.usage;
        }

        boolean differs(Track track) {
            int value = read(track);
            return value >= 0 && id >= 0 && value != id;
        }

        String label(Track track) {
            int actual = read(track);
            if (actual >= 0) return channel(legacy, actual);
            if (!legacy && track != null && track.stream >= 0)
                return channel(true, track.stream) + "，用途未确认";
            return "未确认";
        }
    }

    static final class Track {
        final int stream, usage;

        Track(int stream, int usage) {
            this.stream = stream;
            this.usage = usage;
        }
    }

    private final int mode, selected, cachedTts, selectedTts;
    private final Port mediaPort, navPort;
    private final Track media, nav;

    RouteStatus(int mode, int selected, int cachedTts, int selectedTts,
                Port mediaPort, Port navPort, Track media, Track nav) {
        this.mode = mode;
        this.selected = selected;
        this.cachedTts = cachedTts;
        this.selectedTts = selectedTts;
        this.mediaPort = mediaPort;
        this.navPort = navPort;
        this.media = media;
        this.nav = nav;
    }

    private String count() {
        String wanted = selected == 1 ? "设置单轨" : selected == 2 ? "设置双轨" : "设置未确认";
        if (mode == -1) return wanted + "，CarLife 未连接。连接后再查看音轨";
        if (mode != 1 && mode != 2) return wanted + "，当前音轨未确认";
        String pair = wanted + (mode == 1 ? "，当前单轨" : "，当前双轨");
        if (selected != 1 && selected != 2) return pair;
        return pair + (selected == mode ? "，轨数无需重连" : "，切换轨数需重连 CarLife");
    }

    private String tracks() {
        if (mode == 1) {
            // The same track can be reused across guidance and music. Its current role isn't known.
            if (media == null || media.stream < 0) return "共用音轨的通道未确认";
            return "共用音轨　" + channel(true, media.stream)
                    + (media.usage >= 0 ? " · " + channel(false, media.usage) : "");
        }
        return "媒体轨　" + mediaPort.label(media) + "\n导航轨　" + navPort.label(nav);
    }

    private String navigation() {
        if (mode == 1) return "当前单轨，媒体和导航共用音轨";
        if (mode != 2 || cachedTts < 0 || selectedTts < 0) return "当前导航模式未确认";
        String cached = "导航模式设置 " + selectedTts + "，初始化记录 " + cachedTts;
        if (cachedTts == selectedTts) return cached + "，模式无需重连";
        // o8 chooses cd (3) or ed (all others) on connection. ed caches its first value.
        if (selectedTts == 3 || cachedTts == 3) return cached + "，切换导航模式需重连 CarLife";
        return cached + "，模式未变，重启应用可刷新记录";
    }

    String stateLabel() {
        if (mode == -1) return "未连接";
        return mode == 1 ? "当前单轨" : mode == 2 ? "当前双轨" : "未确认";
    }

    String guidance() {
        String choice = selected == 1 ? "已选单轨" : selected == 2 ? "已选双轨" : "设置未确认";
        if (mode == -1) return choice + "，连接后可查看实际通道";
        if (mode != 1 && mode != 2) return choice + "，请稍后刷新";
        if (selected != 1 && selected != 2) return choice;
        return choice + (selected == mode ? "，轨数无需重连" : "，重连 CarLife 后生效");
    }

    String details() {
        if (mode != 1 && mode != 2) return "";
        String line = tracks();
        if (mode == 2 && (mediaPort.differs(media) || navPort.differs(nav))) {
            line += "\n通道与设置不同，等音轨重建后再看，必要时重连";
        }
        if (mode == 2 && cachedTts != selectedTts) line += "\n" + navigation();
        return line;
    }

    /** Text-only summaries for the existing detailed settings. */
    public String format(int section) {
        if (section == 2) {
            return navigation() + (mode == 2 ? "\n系统报告的通道　" + tracks() : "");
        }
        String line = count();
        if (mode != 1 && mode != 2) return line;
        return line + "\n" + (section == 1 ? tracks() : details());
    }
}
