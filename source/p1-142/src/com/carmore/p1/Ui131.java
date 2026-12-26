package com.carmore.p1;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;

/** Keeps the original launcher controls and listeners. No activity or view is retained globally. */
public final class Ui131 {
    private Ui131() {}

    private static final class Picker extends LinearLayout {
        final LinearLayout body;
        final Button action;

        Picker(ScrollView scroll, LinearLayout body, Button action) {
            super(scroll.getContext());
            this.body = body;
            this.action = action;
            setOrientation(VERTICAL);
            body.removeView(action);
            addView(scroll, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
            LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            lp.gravity = Gravity.CENTER_HORIZONTAL;
            float dp = getResources().getDisplayMetrics().density;
            lp.setMargins(Math.round(dp * 8), Math.round(dp * 4), Math.round(dp * 8), Math.round(dp * 12));
            addView(action, lp);
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            super.onMeasure(widthSpec, heightSpec);
            // The original HomeLayout.fit sets the button's text size and minimum height
            // while measuring the weighted scroll area. Account for that on the first frame.
            if (action.getVisibility() != GONE && action.isLayoutRequested())
                super.onMeasure(widthSpec, heightSpec);
        }
    }

    /** Attach before setContentView. Only the last button leaves the scrollable content.
     * A GONE action reserves no space. Other controls remain in the original hierarchy. */
    public static void attach(ViewGroup parent, ScrollView scroll, ViewGroup.LayoutParams params) {
        View root = scroll.getChildAt(0);
        if (root instanceof LinearLayout && ((LinearLayout) root).getChildAt(0) instanceof LinearLayout) {
            LinearLayout body = (LinearLayout) ((LinearLayout) root).getChildAt(0);
            if (body.getChildCount() == 5 && body.getChildAt(4) instanceof Button) {
                parent.addView(new Picker(scroll, body, (Button) body.getChildAt(4)), params);
                return;
            }
        }
        parent.addView(scroll, params);
    }

    /** HomeLayout still sizes the original button using its own compact/regular rules. */
    public static View action(LinearLayout body, int index) {
        ViewParent root = body.getParent();
        ViewParent scroll = root == null ? null : root.getParent();
        ViewParent parent = scroll == null ? null : scroll.getParent();
        if (parent instanceof Picker && ((Picker) parent).body == body && index == 4)
            return ((Picker) parent).action;
        return body.getChildAt(index);
    }

    public static void visible(View scroll, int visibility) {
        scroll.setVisibility(visibility);
        if (scroll.getParent() instanceof Picker)
            ((Picker) scroll.getParent()).setVisibility(visibility);
    }

    public static void background(View root, int color) {
        root.setBackgroundColor(color);
        ViewParent scroll = root.getParent();
        if (scroll != null && scroll.getParent() instanceof Picker)
            ((Picker) scroll.getParent()).setBackgroundColor(color);
    }

    /** Only CarlifeActivity.I's exit prompt uses this hook. The two buttons keep their
     * own text, focus and click listeners. The shared XML selector remains unchanged. */
    public static void exit(Dialog dialog) {
        View first = dialog.findViewById(0x7f0a00d0);
        View second = dialog.findViewById(0x7f0a00d1);
        if (first == null || second == null || first.getParent() != second.getParent()) return;
        boolean rtl = first.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        int color = first.getResources().getColor(0x7f06001f); // accent_soft, including night
        style(first, rtl, second.getVisibility() == View.GONE, color);
        style(second, !rtl, first.getVisibility() == View.GONE, color);
    }

    static void style(View button, boolean right, boolean single, int color) {
        float radius = 18 * button.getResources().getDisplayMetrics().density;
        float br = (right || single) ? radius : 0;
        float bl = (!right || single) ? radius : 0;
        StateListDrawable selector = new StateListDrawable();
        for (int state : new int[]{android.R.attr.state_pressed, android.R.attr.state_focused}) {
            GradientDrawable corner = new GradientDrawable();
            corner.setColor(color);
            corner.setCornerRadii(new float[]{0,0,0,0, br,br, bl,bl});
            selector.addState(new int[]{state}, corner);
        }
        selector.addState(new int[0], new ColorDrawable(Color.TRANSPARENT));
        button.setBackground(selector);
    }
}
