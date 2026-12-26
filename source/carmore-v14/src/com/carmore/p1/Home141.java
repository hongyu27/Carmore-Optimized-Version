// SPDX-License-Identifier: GPL-3.0-only
package com.carmore.p1;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.view.View;
import android.widget.TextView;
import java.lang.ref.WeakReference;
import java.util.ArrayList;

/** Menu preference and one-shot dispatch from the phone chooser. UI thread only.
 * The old fields describe the current page and remain available to recovery. */
public final class Home141 implements Runnable {
    private static final String KEY = "home_mode_141";
    private static final int USB = 0, AP = 1, DIRECT = 3, NONE = -1;
    private static WeakReference<Activity> pending;
    private static int requested = NONE;
    private static int revision;
    private final WeakReference<Activity> owner;
    private final View root;
    private final int stamp;
    private final long phoneRevision;
    private int focusRetries;

    private Home141(Activity activity, View page) {
        owner = new WeakReference<>(activity);
        root = page;
        stamp = revision;
        phoneRevision = Pairing131.version();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("carmore_p1", Context.MODE_PRIVATE);
    }

    private static boolean valid(int mode) {
        return mode == USB || mode == AP || mode == DIRECT;
    }

    private static int saved(Context c) {
        if (c == null || Build.VERSION.SDK_INT < 24) return NONE;
        try {
            int mode = prefs(c).getInt(KEY, NONE);
            return valid(mode) ? mode : NONE;
        } catch (ClassCastException invalid) {
            return NONE;
        }
    }

    // Before any dock action can alter the current mode, adopt the 140 value.
    public static int initial(int legacy) {
        Activity a = Legacy.host();
        if (Build.VERSION.SDK_INT < 24 || a == null) return legacy;
        if (saved(a) == NONE) {
            int mode = Manual.preferred(a) ? DIRECT : (legacy == AP ? AP : USB);
            prefs(a).edit().putInt(KEY, mode).apply();
        }
        return legacy;
    }

    public static int options(ArrayList<String> labels, ArrayList<Integer> modes, int legacy) {
        int fallback = Manual.options(labels, modes, legacy);
        int mode = saved(Legacy.host());
        return mode == NONE ? fallback : mode;
    }

    public static boolean summary(TextView value) {
        int mode = saved(value == null ? null : value.getContext());
        if (mode == NONE) return Manual.summary(value);
        if (mode == DIRECT) value.setText("Wi-Fi 直连");
        else value.setText(mode == USB ? 0x7f1201b0 : 0x7f1201ae);
        return true;
    }

    private static void note(String source, int mode) {
        Legacy.log("home141 source=" + source + " mode=" +
                (mode == USB ? "usb" : mode == AP ? "hotspot" : mode == DIRECT ? "direct" : "busy"));
    }

    private static void clear() {
        pending = null;
        requested = NONE;
        revision++;
    }

    // An explicit pick always wins over any delayed cold-window callback.
    static void cancelPosted() { clear(); }

    // Only the settings list invokes this method. Dock and retry callbacks do not.
    public static boolean select(int mode) {
        if (!valid(mode) || Build.VERSION.SDK_INT < 24) return Manual.select(mode);
        Activity a = Legacy.host();
        if (!Manual.visible(a)) return true;
        clear();
        if (Manual.active() || !Legacy.idle()) {
            note("setting", NONE);
            Manual.toast(a, "请先结束当前连接，再修改默认方式");
            return true;
        }
        prefs(a).edit().putInt(KEY, mode).apply();
        note("setting", mode);
        return Manual.select(mode);
    }

    /** CarlifeActivity is not exported. The home launch is MAIN/LAUNCHER.
     * USB attach, service recovery, task history and ordinary resume never rearm. */
    public static int begin(Activity a, Intent intent, int legacy) {
        clear();
        if (Build.VERSION.SDK_INT < 24 || !Manual.visible(a) || a != Legacy.host()
                || intent == null || !Intent.ACTION_MAIN.equals(intent.getAction())
                || !intent.hasCategory(Intent.CATEGORY_LAUNCHER)
                || (intent.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
                || intent.hasExtra("device")) return NONE;
        initial(legacy);
        if (Manual.active() || !Legacy.idle()) {
            note("home", NONE);
            return NONE;
        }
        int mode = saved(a);
        if (!valid(mode)) return NONE;
        prefs(a).edit().putBoolean("direct_default", mode == DIRECT).apply();
        pending = new WeakReference<>(a);
        requested = mode;
        note("home", mode);
        return mode;
    }

    /** Called after J has installed the screen. Consume even when busy so that
     * permission returns, layout refreshes or a different page cannot retry. */
    public static boolean ready(View page, int legacy) {
        Activity a = Legacy.host();
        if (pending == null || a == null || a != pending.get()) return false;
        int mode = requested;
        clear();
        if (page == null || !Manual.visible(a) || Manual.active() || !Legacy.idle()) return false;
        if (mode == DIRECT && Manual.preferred(a)) page.post(new Home141(a, page));
        return mode == AP && legacy == AP && !Manual.preferred(a);
    }

    @Override public void run() {
        Activity a = owner.get();
        if (stamp != revision || !Manual.visible(a) || a != Legacy.host()
                || !root.isShown() || root.getWindowToken() == null || !Manual.preferred(a)
                || Manual.active() || !Legacy.idle()) return;
        // A cold window can still be gaining focus during the first layout.
        // Never start a radio operation in the background or on a later resume.
        if (!root.hasWindowFocus() && (focusRetries!=0 || Pairing131.read(a)!=null)) {
            if (focusRetries++ < 6) root.postDelayed(this,60);
            else Legacy.log("direct142 action=stale");
            return;
        }
        revision++;
        Manual.selectHome(phoneRevision);
    }
}
