package com.carmore.carlife;

import android.content.res.Resources;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** IDs belong to the pinned 116 layout, in both standard and hdpi variants. */
final class AudioOptions {
    private static final int[] VALUES = {0x7f0a0270, 0x7f0a01b6, 0x7f0a004b,
            0x7f0a004e, 0x7f0a0051, 0x7f0a01b2};

    private AudioOptions() {}

    static int dp(View v, int n) {
        return Math.round(v.getResources().getDisplayMetrics().density * n);
    }

    static GradientDrawable rounded(View v, int fill, int radius) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(fill);
        bg.setCornerRadius(dp(v, radius));
        return bg;
    }

    @SuppressWarnings("deprecation")
    static int color(View v, int id, int fallback) {
        try {
            return v.getResources().getColor(id);
        } catch (Resources.NotFoundException missing) {
            return fallback;
        }
    }

    @SuppressWarnings("deprecation")
    static void frame(View v) {
        // Resolve afresh when switching themes, including when the resource ID is unchanged.
        try {
            v.setBackground(v.getResources().getDrawable(0x7f080076));
        } catch (Resources.NotFoundException missing) {
            GradientDrawable border = rounded(v, 0, 20);
            border.setStroke(Math.max(1,dp(v,1)), 0xff91a5bf);
            v.setBackground(border);
        }
    }

    private static void wrap(TextView text) {
        text.setSingleLine(false);
        text.setEllipsize(null);
        text.setHorizontallyScrolling(false);
        text.setMaxLines(Integer.MAX_VALUE);
    }

    private static void sizeValue(LinearLayout row, int width) {
        if (!(row.getChildAt(1) instanceof TextView)) return;
        TextView value = (TextView) row.getChildAt(1);
        int limit = width > 0 ? Math.min(dp(row, 240), Math.round(width * 0.42f)) : dp(row, 178);
        if (value.getMaxWidth() != limit) value.setMaxWidth(limit);
    }

    // One listener shared across the six original rows. It never retains a page or a player.
    private static final View.OnLayoutChangeListener WIDTH = new View.OnLayoutChangeListener() {
        @Override public void onLayoutChange(View row, int l, int t, int r, int b,
                                              int oldL, int oldT, int oldR, int oldB) {
            if (r > l && r-l != oldR-oldL) sizeValue((LinearLayout) row, r-l);
        }
    };

    static void fit(LinearLayout card) {
        for (int id : VALUES) {
            View child = card.findViewById(id);
            if (!(child instanceof TextView) || !(child.getParent() instanceof LinearLayout)) continue;
            LinearLayout row = (LinearLayout) child.getParent();
            if (row.getOrientation() != LinearLayout.HORIZONTAL || row.getChildAt(1) != child
                    || !(row.getChildAt(0) instanceof LinearLayout)) continue;
            LinearLayout captions = (LinearLayout) row.getChildAt(0);
            for (int i=0; i<captions.getChildCount(); i++) {
                View line = captions.getChildAt(i);
                if (line instanceof TextView) {
                    TextView label = (TextView) line;
                    wrap(label);
                    // The 116 picker offers both standard and enhanced microphones.
                    if (id == 0x7f0a01b6 && "选择车机或手机麦克风（均为增强版）".contentEquals(label.getText())) {
                        label.setText("选择车机或手机麦克风");
                    }
                }
            }
            captions.setPadding(captions.getPaddingLeft(), captions.getPaddingTop(),
                    dp(row, 8), captions.getPaddingBottom());
            TextView value = (TextView) child;
            wrap(value);
            value.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            sizeValue(row, row.getWidth());
            row.removeOnLayoutChangeListener(WIDTH);
            row.addOnLayoutChangeListener(WIDTH);
        }
    }
}
