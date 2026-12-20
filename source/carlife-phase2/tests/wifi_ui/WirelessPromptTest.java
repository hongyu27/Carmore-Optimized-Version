package com.carmore.carlife;

import android.os.Handler;
import android.os.SystemClock;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import java.util.concurrent.atomic.AtomicReference;

/** Exercise the actual wireless gate and UI against a deterministic main queue. */
public final class WirelessPromptTest {
    private static final String A = "192.168.43.9", B = "192.168.43.11";
    private static final int LABEL = 0x7f0a00ea, HINT = 0x7f0a01a9, CARD = 0x7f0a00e9;

    private static View page() {
        View root = new View();
        for (int id : new int[]{CARD, 0x7f0a01a5, 0x7f0a01a6, 0x7f0a01a7})
            root.children.put(id, new View());
        for (int id : new int[]{LABEL, HINT, 0x7f0a01a3, 0x7f0a0256})
            root.children.put(id, new TextView());
        root.children.put(0x7f0a01a2, new ImageView());
        return root;
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static void advance(long ms) {
        SystemClock.now += ms;
        Handler.advance(ms);
    }

    private static int writes(View page) {
        int total = 0;
        for (View item : page.children.values())
            if (item instanceof TextView) total += ((TextView)item).writes;
        return total;
    }

    public static void main(String[] args) throws Exception {
        View first = page(), card = first.findViewById(CARD);
        TextView label = first.findViewById(LABEL), hint = first.findViewById(HINT);
        hint.setText(0x7f12012b); // ac1.J writes the stock hint before every bind.
        check(!WirelessPrompt.bind(first, 1));
        String hotspot = hint.text;
        for (String word : new String[]{"手机连车机热点", "同一网络", "手机热点", "CarWith", "CarLife", "发起连接"})
            check(hotspot.contains(word));
        String notice = WirelessPrompt.tapHint(WirelessExit.HOTSPOT);
        check(notice.contains("同一网络") && notice.contains("手机") && notice.contains("发起连接"));
        hint.setText("正在建立连接");
        check(!WirelessPrompt.refresh(first) && hint.text.equals("正在建立连接"));
        hint.setText(0x7f12012b);
        check(!WirelessPrompt.bind(first, 1) && hint.text.equals(hotspot));
        check(label.text.equals("热点") && !label.single && !hint.single);
        check(WirelessPrompt.tapEvent(WirelessExit.HOTSPOT).contains("target=discovery"));
        check(!WirelessPrompt.tapHint(WirelessExit.HOTSPOT).contains("正在"));
        check(WirelessPrompt.tapEvent(WirelessExit.RETRY).contains("target=last"));
        check(WirelessPrompt.tapHint(WirelessExit.RETRY).contains("上次"));
        check(WirelessPrompt.tapEvent(WirelessExit.CONFIRM).contains("target=request"));
        check(WirelessPrompt.tapHint(WirelessExit.CONFIRM).contains("已确认"));
        check(WirelessPrompt.tapEvent(WirelessExit.WAIT).contains("target=none"));
        check(WirelessPrompt.tapHint(WirelessExit.WAIT).contains("CarWith"));
        check(WirelessPrompt.click() == -1);
        advance(0);
        WirelessExit.pause(null, A);
        check(WirelessPrompt.bind(first, 1));
        check(hint.text.contains("无线重连"));
        check(WirelessPrompt.click() == 0);
        advance(0);
        card.pressed = true;

        // The candidate cannot be confirmed by tapping before the UI is updated.
        check(WirelessExit.offer(A));
        long id = WirelessExit.requestId();
        check(id != 0 && !WirelessExit.offer(B));
        AtomicReference<Throwable> error = new AtomicReference<>();
        Thread[] workers = new Thread[8];
        for (int i = 0; i < workers.length; i++) {
            workers[i] = new Thread(() -> {
                try {
                    for (int j = 0; j < 50; j++) WirelessPrompt.request();
                } catch (Throwable ex) { error.set(ex); }
            });
            workers[i].start();
        }
        for (Thread worker : workers) worker.join();
        check(error.get() == null && Handler.size() == 2);  // one refresh, one address expiry
        check(WirelessExit.press(WirelessPrompt.click()) == 0);
        advance(0);
        check(!card.pressed && card.cancelled == 2);
        check(label.text.equals("确认连接") && hint.text.contains("确认连接"));
        check(Handler.size() == 1 && WirelessPrompt.click() == id);
        advance(0);

        // Settings return, retained page and recreation share the original deadline.
        advance(12000);
        check(WirelessPrompt.bind(first, 1));
        View second = page();
        TextView next = second.findViewById(LABEL);
        check(WirelessPrompt.bind(second, 1));
        WirelessPrompt.unbind(first);
        check(!WirelessPrompt.refresh(first));
        advance(17999);
        check(next.text.equals("确认连接"));
        advance(1);
        check(next.text.equals("无线重连") && Handler.size() == 1 && WirelessExit.held());
        check(label.text.equals("确认连接"));  // old page untouched
        TextView help = second.findViewById(HINT);
        TextView title = second.findViewById(0x7f0a01a3);
        check(help.text.contains("无线重连"));
        advance(89999);
        check(next.text.equals("无线重连") && WirelessExit.retryRemainingMs() == 1);
        View secondCard = second.findViewById(CARD);
        secondCard.pressed = true;
        advance(1);
        check(next.text.equals("连接帮助") && title.text.contains("手机") && help.text.contains("CarWith"));
        check(help.text.contains("车机") && help.text.contains("确认连接") && !secondCard.pressed);
        check(Handler.size() == 0 && WirelessExit.held());
        check(WirelessExit.press(WirelessPrompt.click()) == WirelessExit.WAIT);
        advance(0);

        // Repeated callbacks keep the posted layout; repair a changed view and a night switch.
        ImageView icon = second.findViewById(0x7f0a01a2);
        int textWrites = writes(second), iconWrites = icon.writes;
        for (int i = 0; i < 50; i++) check(WirelessPrompt.refresh(second));
        check(writes(second) == textWrites && icon.writes == iconWrites);
        title.setText("过期提示");
        icon.setImageResource(0x7f080120);
        check(WirelessPrompt.refresh(second) && title.text.contains("手机") && icon.image == 0x7f08011f);
        check(writes(second) == textWrites + 2 && icon.writes == iconWrites + 2);
        icon.uiMode ^= 0x30;
        check(WirelessPrompt.refresh(second) && icon.writes == iconWrites + 3);

        // A held help tap may never redial a newly available phone, even before the redraw.
        secondCard.pressed = true;
        long helpTap = WirelessPrompt.click();
        WirelessExit.pause(null, A);
        check(WirelessExit.press(helpTap) == 0 && WirelessExit.held());
        advance(0);
        check(next.text.equals("无线重连") && !secondCard.pressed && !WirelessExit.claim(A));
        WirelessExit.network(11);
        check(WirelessPrompt.refresh(second) && next.text.equals("连接帮助"));

        // An invalidated prompt must not accept a replacement peer on a queued tap.
        secondCard.pressed = true;
        check(WirelessExit.offer(A));
        check(WirelessExit.press(WirelessPrompt.click()) == 0 && !WirelessExit.claim(A));
        WirelessPrompt.request();
        advance(0);
        check(!secondCard.pressed && next.text.equals("确认连接"));
        WirelessExit.network(11);
        check(WirelessExit.offer(B));
        check(WirelessExit.press(WirelessPrompt.click()) == 0);
        advance(0);
        check(WirelessExit.press(WirelessPrompt.click()) == WirelessExit.CONFIRM);
        check(WirelessExit.press(WirelessPrompt.click()) == 0);
        check(!WirelessPrompt.bind(second, 1) && next.text.equals("热点"));
        check(help.text.equals(hotspot));
        advance(0);
        check(WirelessExit.claim(B));
        check(WirelessExit.failed());
        WirelessPrompt.request();
        advance(0);
        check(help.text.contains("CarWith") && title.text.contains("未连上") && next.text.equals("连接帮助"));
        WirelessExit.pause(null, A);
        check(WirelessPrompt.refresh(second) && help.text.contains("无线重连"));
        check(WirelessExit.press(WirelessPrompt.click()) == WirelessExit.RETRY);
        advance(0);
        check(help.text.equals(hotspot));
        check(WirelessExit.claim(A) && WirelessExit.failed());
        WirelessPrompt.request();
        advance(0);
        check(title.text.contains("未连上") && help.text.contains("CarWith"));
        check(next.text.equals("无线重连") && WirelessExit.retryRemainingMs() > 0);
        WirelessExit.network(11);

        // Switching to wired and destroying the view must cancel all prompt work.
        check(WirelessExit.offer(A));
        WirelessPrompt.request();
        help.setText("有线重连");
        check(!WirelessPrompt.bind(second, 0));
        advance(0);
        check(help.text.equals("有线重连"));
        check(next.text.equals("热点") && Handler.size() == 0);
        check(WirelessPrompt.bind(second, 1));
        SystemClock.now += 30000; // deep sleep does not advance Handler uptime
        check(WirelessPrompt.refresh(second) && next.text.equals("连接帮助"));
        check(Handler.size() == 0);
        check(WirelessExit.offer(B));
        check(WirelessPrompt.refresh(second) && next.text.equals("确认连接"));
        WirelessPrompt.unbind(second);
        advance(30000);
        check(Handler.size() == 0 && WirelessExit.held() && !WirelessExit.pending());
        WirelessExit.pause(null, B);
        check(WirelessExit.press(0) == WirelessExit.RETRY && WirelessExit.claim(B));
        check(WirelessExit.connected(null, B));
        advance(1500);
        check(WirelessExit.press(helpTap) == 0 && WirelessExit.press(-1) == WirelessExit.HOTSPOT);
        System.out.println("Wireless prompt: main queue, stale clicks, expiry, retry and page lifecycle passed");
    }
}
