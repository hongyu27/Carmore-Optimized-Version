package com.carmore.carlife;

import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.concurrent.atomic.AtomicBoolean;

/** Main-thread presentation only. Incoming requests never switch screens or start projection. */
public final class WirelessPrompt {
    private WirelessPrompt() {}

    // Shared by both frag_main layouts of the pinned 116 shell. Reuse the
    // existing rounded, outlined card, its click listener and day/night colors.
    private static final int CARD = 0x7f0a00e9, LABEL = 0x7f0a00ea;
    private static final int ICON = 0x7f0a01a2, TITLE = 0x7f0a01a3, HINT = 0x7f0a01a9;
    private static final int SPINNER = 0x7f0a01a5, PANEL = 0x7f0a01a6, RETRY = 0x7f0a01a7;
    private static final int STATUS = 0x7f0a0256;
    static final String HOTSPOT_HINT = "手机连车机热点，或两端连入同一网络（含手机热点）。从手机 CarWith 或 CarLife 发起连接。";
    private static final String PHONE = "已取消？请从手机 CarWith 或 CarLife 重新发起";
    private static final String PHONE_CONFIRM = "用手机 CarWith 或 CarLife 发起，再在车机点「确认连接」";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final AtomicBoolean queued = new AtomicBoolean();
    private static WeakReference<View> page = new WeakReference<>(null);
    private static WeakReference<?> wirelessIcon;
    private static int iconMode;
    private static long shown, secondary;
    private static boolean paused;

    private static final Runnable EXPIRY = new Runnable() {
        @Override public void run() { update(false); }
    };
    private static final Runnable REFRESH = new Runnable() {
        @Override public void run() {
            queued.set(false);
            update(false);
        }
    };

    /** Safe on a transport worker. Coalesce repeated announcements from the same phone. */
    public static void request() {
        if (queued.compareAndSet(false, true) && !MAIN.postDelayed(REFRESH, 0)) queued.set(false);
    }

    /** Return only the ID actually drawn, never a newer or as-yet unseen request.
     * The owner checks ID and deadline under its lock before accepting a click. */
    public static long click() {
        request();
        return paused ? shown : -1;
    }

    public static String tapEvent(int action) {
        switch (action) {
            case WirelessExit.HOTSPOT: return "wireless tap action=hotspot target=discovery";
            case WirelessExit.RETRY: return "wireless tap action=retry target=last";
            case WirelessExit.CONFIRM: return "wireless tap action=confirm target=request";
            default: return "wireless tap action=wait target=none";
        }
    }

    public static String tapHint(int action) {
        switch (action) {
            case WirelessExit.HOTSPOT: return "连到同一网络后，用手机 CarWith 或 CarLife 发起连接";
            case WirelessExit.RETRY: return "正在尝试连接上次的手机";
            case WirelessExit.CONFIRM: return "已确认，正在尝试连接手机";
            default: return PHONE_CONFIRM;
        }
    }

    private static void cancelTap(View view) {
        if (view == null) return;
        view.cancelPendingInputEvents();
        view.setPressed(false);
    }

    // Reuse the outlined, wrapping title. The bottom card remains the only
    // confirmation action. Never retain an Activity or a View in the listener.
    private static void secondaryAction(TextView title, final long action) {
        if (title == null || action == secondary) return;
        cancelTap(title);
        secondary = action;
        if (action == 0) {
            title.setOnClickListener(null);
            title.setClickable(false);
            return;
        }
        title.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) {
                View owner = page.get();
                if (owner == null || owner.findViewById(TITLE) != view || secondary != action) return;
                if (action > 0) WirelessExit.dismiss(action);
                else WirelessExit.resumeRequests(-action);
                update(false);
            }
        });
    }

    public static void unbind(View root) {
        if (root != page.get()) return;
        if (root != null) {
            cancelTap(root.findViewById(CARD));
            cancelTap(root.findViewById(RETRY));
            secondaryAction(root.findViewById(TITLE), 0);
        }
        secondary = 0;
        MAIN.removeCallbacks(EXPIRY);
        page.clear();
        wirelessIcon = null;
        paused = false;
        shown = 0;
    }

    /** Only ac1.J selects the current page. A late callback cannot reattach an old one. */
    public static boolean bind(View root, int option) {
        if (root == null) return false;
        View previous = page.get();
        if (previous != root || option != 1) unbind(previous);
        TextView label = root.findViewById(LABEL);
        if (option != 1) {
            text(label, "热点");
            return false;
        }
        if (previous != root) {
            page = new WeakReference<>(root);
            label.setGravity(Gravity.CENTER);
            label.setSingleLine(false);
            label.setEllipsize(null);
            TextView hint = root.findViewById(HINT);
            if (hint != null) {
                hint.setSingleLine(false);
                hint.setEllipsize(null);
            }
        }
        return update(true);
    }

    public static boolean refresh(View root) {
        return root != null && root == page.get() && update(false);
    }

    // The shell may write its own messages between callbacks. Compare with
    // the actual control, not a cached string or a previous request ID.
    private static void text(TextView view, String value) {
        if (view != null && !value.contentEquals(view.getText())) view.setText(value);
    }

    private static void showIcon(ImageView icon, boolean binding) {
        int mode = icon.getResources().getConfiguration().uiMode;
        if (!binding && paused && wirelessIcon != null && iconMode == mode
                && icon.getDrawable() != null && icon.getDrawable() == wirelessIcon.get()) return;
        icon.setImageResource(0x7f08011f);
        wirelessIcon = new WeakReference<>(icon.getDrawable());
        iconMode = mode;
    }

    private static boolean update(boolean binding) {
        MAIN.removeCallbacks(EXPIRY);
        View root = page.get();
        if (root == null) {
            unbind(null);
            return false;
        }
        boolean waiting = WirelessExit.held();
        long grant = WirelessExit.grantRemainingMs();
        if (grant > 0) MAIN.postDelayed(EXPIRY, grant);
        // J writes 116's stock hotspot example before each bind. An
        // ordinary discovery callback must not overwrite connection progress.
        if (!waiting && (binding || paused)) {
            text(root.findViewById(LABEL), "热点");
            text(root.findViewById(HINT), HOTSPOT_HINT);
        }
        if (!waiting && !paused) return false;
        long id = waiting ? WirelessExit.requestId() : 0;
        long remaining = id != 0 ? WirelessExit.remainingMs() : 0;
        if (remaining <= 0) id = 0;
        if (waiting && id == 0) {
            remaining = WirelessExit.retryRemainingMs();
            if (remaining <= 0) id = WirelessExit.HELP_DISPLAY;
        }
        if (shown != id || paused != waiting) {
            // A finger resting on “无线重连” cannot confirm a request that
            // appeared mid-gesture. Also cancel a queued tap after expiry.
            cancelTap(root.findViewById(CARD));
            cancelTap(root.findViewById(RETRY));
        }
        TextView label = root.findViewById(LABEL);
        TextView title = root.findViewById(TITLE);
        TextView hint = root.findViewById(HINT);
        TextView status = root.findViewById(STATUS);
        long quiet = waiting && id <= 0 ? WirelessExit.quietId() : 0;
        secondaryAction(title, id > 0 ? id : -quiet);
        if (waiting) {
            text(label, id > 0 ? "确认连接" : id == 0 ? "无线重连" : "连接帮助");
            root.findViewById(SPINNER).setVisibility(View.GONE);
            root.findViewById(PANEL).setVisibility(View.VISIBLE);
            View retryButton = root.findViewById(RETRY);
            if (retryButton != null) retryButton.setVisibility(View.GONE);
            showIcon(root.findViewById(ICON), binding);
            if (id > 0) {
                text(title, "暂不连接");
                text(hint, "确认连接前手机可能无网");
                text(status, "请在30秒内确认");
            } else if (quiet != 0) {
                text(title, "恢复手机请求");
                text(hint, id == 0 ? "可点「无线重连」。手机无网请断开车机热点"
                        : "手机无网请断开车机热点。恢复后用 CarWith 发起，在车机点「确认连接」");
                text(status, "重复请求已暂停");
            } else {
                boolean retry = id == 0;
                boolean failed = WirelessExit.retryFailed();
                text(title, failed ? "未连上手机" : retry ? "无线投屏已断开" : "请从手机发起");
                text(hint, failed ? PHONE : !retry ? PHONE_CONFIRM : "手机发起或点「无线重连」");
                text(status, retry ? "等待手动连接" : "等待手机请求");
            }
        } else {
            title.setText(0x7f12012e);
            status.setText(0x7f12047e);
        }
        shown = id;
        paused = waiting;
        // Use the owner's remaining lifetime. Redrawing the page or opening
        // settings must never grant a new 30-second confirmation window.
        if (remaining > 0) MAIN.postDelayed(EXPIRY, remaining);
        return waiting;
    }
}
