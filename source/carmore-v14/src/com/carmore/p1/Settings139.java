package com.carmore.p1;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.SeekBar;
import android.widget.TextView;

/** Geometry only. Run after the host has built (or reused) the page's card. */
public final class Settings139 implements TextWatcher {
    private static final int NAME = 0x7f0a0076;
    private final TextView name;

    // Keep the single title centered when the user clears the Bluetooth name.
    // The view owns the watcher. Reopening a page must not add more watchers.
    private Settings139(TextView v) { name = v; }
    public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
    public void afterTextChanged(Editable e) {}
    public void onTextChanged(CharSequence s, int start, int before, int count) {
        name.setVisibility(s.length() == 0 ? View.GONE : View.VISIBLE);
    }

    private static int dp(View v, int value) {
        return Math.round(value * v.getResources().getDisplayMetrics().density);
    }

    // Some audio and key rows have a second horizontal container inside the card.
    private static LinearLayout options(View card) {
        if (!(card instanceof LinearLayout) || card.getBackground() == null) return null;
        LinearLayout line = (LinearLayout)card;
        if (line.getChildCount() == 1 && line.getChildAt(0) instanceof LinearLayout)
            line = (LinearLayout)line.getChildAt(0);
        if (line.getOrientation() != LinearLayout.HORIZONTAL) return null;
        for (int i = 0; i < line.getChildCount() - 1; i++) {
            View v = line.getChildAt(i);
            if (v.getVisibility() == View.GONE) continue; // the host hides decorative icons
            if (!(v instanceof LinearLayout) || !(v.getLayoutParams() instanceof LinearLayout.LayoutParams)
                    || ((LinearLayout.LayoutParams)v.getLayoutParams()).weight <= 0) return null;
            LinearLayout text = (LinearLayout)v;
            if (text.getOrientation() != LinearLayout.VERTICAL || !(text.getChildAt(0) instanceof TextView)
                    || !(line.getChildAt(i + 1) instanceof TextView)) return null;
            return text;
        }
        return null;
    }

    private static void columns(LinearLayout text) {
        LinearLayout line = (LinearLayout)text.getParent();
        line.setBaselineAligned(false);
        line.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams)text.getLayoutParams();
        lp.setMargins(0, 0, dp(text, 12), 0);
        text.setLayoutParams(lp);
        View sub = text.getChildAt(1);
        if (sub instanceof TextView && sub.getLayoutParams() instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams below = (LinearLayout.LayoutParams)sub.getLayoutParams();
            below.topMargin = dp(text, 2);
            sub.setLayoutParams(below);
            if ("p1.help".equals(sub.getTag())) sub.setPadding(0, 0, 0, 0);
            if (sub.getId() == NAME && sub.getTag(NAME) == null) {
                TextView value = (TextView)sub;
                Settings139 watcher = new Settings139(value);
                value.setTag(NAME, watcher);
                value.addTextChangedListener(watcher);
                watcher.onTextChanged(value.getText(), 0, 0, 0);
            }
        }
        TextView value = (TextView)line.getChildAt(line.indexOfChild(text) + 1);
        if (value.getId() == 0x7f0a0075 || "p1.log".equals(value.getTag())) {
            value.setMinHeight(dp(value, 48));
            value.setGravity(Gravity.CENTER);
        } else {
            value.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        }
    }

    private static boolean slider(View v) {
        if (v.getId() != 0x7f0a013e || !(v instanceof LinearLayout)) return false;
        LinearLayout line = (LinearLayout)v;
        return line.getChildCount() == 3 && line.getChildAt(0) instanceof TextView
                && line.getChildAt(1) instanceof SeekBar && line.getChildAt(2) instanceof TextView;
    }

    private static void alignSlider(LinearLayout line) {
        line.setBaselineAligned(false);
        View title = line.getChildAt(0), control = line.getChildAt(1);
        LinearLayout.LayoutParams label = (LinearLayout.LayoutParams)title.getLayoutParams();
        label.leftMargin = 0;
        title.setLayoutParams(label);
        LinearLayout.LayoutParams bar = (LinearLayout.LayoutParams)control.getLayoutParams();
        bar.height = Math.max(dp(line, 48), bar.height);
        control.setLayoutParams(bar);
        ((TextView)line.getChildAt(2)).setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
    }

    public static void align(View[] pages, int index) {
        if (pages == null || index < 0 || index >= pages.length || !(pages[index] instanceof LinearLayout)) return;
        LinearLayout page = (LinearLayout)pages[index];
        int id = page.getId();
        if (id != 0x7f0a00c2 && id != 0x7f0a00c6 && id != 0x7f0a00c0 && id != 0x7f0a00c4) return;
        if (page.getChildCount() != 1 || !(page.getChildAt(0) instanceof LinearLayout)) return;
        LinearLayout box = (LinearLayout)page.getChildAt(0);
        if (!"carplay_card".equals(box.getTag()) || box.getOrientation() != LinearLayout.VERTICAL) return;
        int edge = dp(box, 16), pad = dp(box, 9), gap = dp(box, 8);
        boolean previous = false;
        for (int i = 0; i < box.getChildCount(); i++) {
            View row = box.getChildAt(i);
            if (!(row.getLayoutParams() instanceof LinearLayout.LayoutParams)) continue;
            LinearLayout.LayoutParams slot = (LinearLayout.LayoutParams)row.getLayoutParams();
            // Only collapse separators created by the host for this exact next row.
            // Keep references intact for subsequent visibility and theme changes.
            if (row.getClass() == View.class && row.getTag() instanceof View
                    && row.getTag() == box.getChildAt(i + 1)) {
                if (previous || options((View)row.getTag()) != null || row.getTag() instanceof Switch
                        || slider((View)row.getTag())) {
                    slot.height = slot.topMargin = slot.bottomMargin = 0;
                    row.setLayoutParams(slot);
                }
                continue;
            }
            LinearLayout text = options(row);
            boolean toggle = id == 0x7f0a00c2 && row instanceof Switch;
            boolean size = id == 0x7f0a00c6 && slider(row);
            if (text == null && !toggle && !size) {
                if (row.getVisibility() != View.GONE) previous = false;
                continue;
            }
            slot.topMargin = previous ? gap : 0;
            slot.bottomMargin = 0;
            row.setLayoutParams(slot);
            row.setPadding(edge, pad, edge, pad);
            row.setMinimumHeight(Math.max(row.getMinimumHeight(), dp(row, 72)));
            if (toggle) {
                ((Switch)row).setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            } else {
                ((LinearLayout)row).setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                if (size) alignSlider((LinearLayout)row);
                else columns(text);
            }
            previous = true;
        }
    }
}
