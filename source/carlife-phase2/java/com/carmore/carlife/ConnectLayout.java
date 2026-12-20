package com.carmore.carlife;

import android.content.res.Configuration;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** CarLife chrome only. Preserve the original fragment, click listeners and themed resources. */
public final class ConnectLayout extends LinearLayout {
    // IDs common to res/layout and res/layout-hdpi in the verified 116 base.
    private static final int DOCK = 0x7f0a019f, HELP = 0x7f0a01a0, ICON = 0x7f0a01a2;
    private static final int TITLE = 0x7f0a01a3, SPINNER = 0x7f0a01a5, PANEL = 0x7f0a01a6;
    private static final int RETRY = 0x7f0a01a7, HINT = 0x7f0a01a9, STATUS = 0x7f0a0256;
    private static final int BACK = 0x7f0a0158, THEME = 0x7f0a006d, CAPTION = 0x7f0a0254;
    private static final int HELP_ITEM = 0x7f0a0148, HELP_LABEL = 0x7f0a0043;
    // CarMorePhoneSwitch.refresh() overlays up to 132x52 dp with a 12 dp margin.
    private static final int SWITCH_END = 152, SWITCH_BOTTOM = 68;

    private final LinearLayout dock;
    private final TextView status, title, hint, retry;
    private final ImageView icon;
    private final ScrollView scroll;
    private final View help;
    private CharSequence previousTitle, previousHint;
    private int width, height;
    private boolean inline;
    private float density, scale;

    public static void page(View view) {
        if (!(view instanceof RelativeLayout)) return;
        RelativeLayout root = (RelativeLayout) view;
        View panel = root.findViewById(PANEL), spinner = root.findViewById(SPINNER);
        View status = root.findViewById(STATUS), dock = root.findViewById(DOCK);
        if (!(panel instanceof RelativeLayout) || !(dock instanceof LinearLayout)
                || !(status instanceof TextView) || spinner == null || panel.getParent() != root
                || dock.getParent() != root || spinner.getParent() != root || status.getParent() != root
                || !(panel.findViewById(TITLE) instanceof TextView)
                || !(panel.findViewById(HINT) instanceof TextView)
                || !(panel.findViewById(RETRY) instanceof TextView)
                || !(panel.findViewById(ICON) instanceof ImageView)) return;
        ConnectLayout layout = new ConnectLayout(root, panel, spinner, (TextView) status, (LinearLayout) dock);
        root.addView(layout, 0, new RelativeLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT));
    }

    private ConnectLayout(RelativeLayout root, View panel, View spinner, TextView state, LinearLayout bar) {
        super(root.getContext());
        status = state;
        dock = bar;
        help = root.findViewById(HELP);
        icon = panel.findViewById(ICON);
        title = panel.findViewById(TITLE);
        hint = panel.findViewById(HINT);
        retry = panel.findViewById(RETRY);
        setOrientation(VERTICAL);
        root.removeView(status);
        root.removeView(panel);
        root.removeView(spinner);
        root.removeView(dock);

        // Keep the status and controls outside the scroller. A long explanation
        // or error message cannot push either off-screen or cover the buttons.
        wrap(status);
        status.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        addView(status, new LayoutParams(WRAP_CONTENT, WRAP_CONTENT));
        FrameLayout center = new Center(spinner);
        addView(center, new LayoutParams(MATCH_PARENT, 0, 1f));
        scroll = new ScrollView(getContext());
        scroll.setFillViewport(true);
        center.addView(scroll, new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT));
        LinearLayout column = new LinearLayout(getContext());
        column.setOrientation(VERTICAL);
        column.setGravity(Gravity.CENTER);
        scroll.addView(column, new FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        column.addView(panel, new LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        center.addView(spinner, new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, Gravity.CENTER));

        frames();
        wrap(title);
        wrap(hint);
        wrap(retry);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        addView(dock, new LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        for (int i = 0; i < dock.getChildCount(); i++) {
            if (!(dock.getChildAt(i) instanceof LinearLayout)) continue;
            LinearLayout card = (LinearLayout) dock.getChildAt(i);
            // Keep original weight, selection backgrounds, day/night colors and click dispatch.
            card.setLayoutParams(new LayoutParams(0, MATCH_PARENT, 1f));
            for (int j = 0; j < card.getChildCount(); j++) {
                View child = card.getChildAt(j);
                if (child instanceof TextView) wrap((TextView) child);
            }
        }
        if (help != null) {
            RelativeLayout.LayoutParams p = new RelativeLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT);
            p.addRule(RelativeLayout.ALIGN_PARENT_START);
            help.setLayoutParams(p);
        }
    }

    // The original ring can be taller than this entire pane. Center the ring
    // and percentage together so "100%" is still visible above the dock.
    private static final class Center extends FrameLayout {
        final View ring, done;
        final TextView percent;

        Center(View spinner) {
            super(spinner.getContext());
            ring = spinner.findViewById(0x7f0a01ee);
            percent = spinner.findViewById(0x7f0a01e8);
            done = spinner.findViewById(0x7f0a01ed);
            if (ring == null || percent == null) return;
            RelativeLayout.LayoutParams p = (RelativeLayout.LayoutParams) ring.getLayoutParams();
            p.removeRule(RelativeLayout.CENTER_IN_PARENT);
            p.addRule(RelativeLayout.CENTER_HORIZONTAL);
            ((RelativeLayout) ring.getParent()).setGravity(Gravity.CENTER_VERTICAL);
            percent.setTextSize(16);
        }

        @Override protected void onMeasure(int ws, int hs) {
            if (ring != null && percent != null) {
                int remaining = MeasureSpec.getSize(hs) - percent.getLineHeight()
                        - AudioOptions.dp(this, 16);
                int limit = Math.max(0, Math.min(remaining, AudioOptions.dp(this, 184)));
                ring.getLayoutParams().width = ring.getLayoutParams().height = limit;
                if (done != null) done.getLayoutParams().height = percent.getLineHeight();
            }
            super.onMeasure(ws, hs);
        }
    }

    private void frames() {
        // bg_setting_card uses the same 1dp outline and 20dp radius as audio options.
        AudioOptions.frame(status);
        AudioOptions.frame(title);
        AudioOptions.frame(hint);
        status.setTextColor(AudioOptions.color(status, 0x7f06009f, status.getCurrentTextColor()));
        title.setTextColor(AudioOptions.color(title, 0x7f0600a1, title.getCurrentTextColor()));
        hint.setTextColor(AudioOptions.color(hint, 0x7f0600a0, hint.getCurrentTextColor()));
    }

    private static void wrap(TextView text) {
        text.setSingleLine(false);
        text.setEllipsize(null);
        text.setGravity(Gravity.CENTER);
    }

    private int dp(int value) { return Math.round(density * value); }

    @Override protected void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        frames();
        width = 0;
        requestLayout();
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        // A new prompt must start at its heading, even when the driver had
        // scrolled to the last line of the previous one on a short display.
        CharSequence heading = title.getText(), detail = hint.getText();
        if (previousTitle != null && scroll.getScrollY() > 0
                && (!TextUtils.equals(previousTitle, heading) || !TextUtils.equals(previousHint, detail))) {
            scroll.scrollTo(0, 0);
        }
        previousTitle = heading;
        previousHint = detail;
    }

    @Override protected void onMeasure(int ws, int hs) {
        DisplayMetrics metrics = getResources().getDisplayMetrics();
        int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs);
        float font = getResources().getConfiguration().fontScale;
        boolean row = h < 180 * metrics.density && w >= 350 * metrics.density &&
                retry.getVisibility() == GONE && title.getParent() instanceof RelativeLayout &&
                title.getParent() == hint.getParent();
        if (w > 0 && h > 0 && (width != w || height != h || density != metrics.density ||
                scale != font || inline != row)) {
            inline = row;
            density = metrics.density;
            scale = font;
            width = w;
            height = h;
            fit();
        }
        super.onMeasure(ws, hs);
    }

    private void fit() {
        int w = Math.round(width / density), h = Math.round(height / density);
        boolean compact = h < 480 || w < 600 || scale > 1.2f && h < 600;
        boolean low = h < 330;
        boolean small = low || w < 420;
        // On an ultra-wide high-density panel the system bar can leave 132dp.
        // The read-only status can shrink. Keep the dock's full touch targets.
        boolean shallow = h < 220;
        int gutter = Math.max(dp(compact ? 12 : 24), (width - dp(1080)) / 2);
        // In the shortest windows the labels share the top 56dp with the
        // switch. Reserve only its compact width (24%, clamped by the shell),
        // plus the 8dp margin and an 8dp gap. Taller screens use the full
        // width beneath the button. Leave all three dock targets untouched.
        boolean besideSwitch = h < 180;
        int end = besideSwitch ? Math.max(gutter, dp(16)
                + Math.max(dp(92), Math.min(dp(132), Math.round(.24f*width)))) : gutter;
        int panelWidth = Math.max(0, width - gutter - end);
        // The host already removed any consumed system bars. Do not subtract them again.
        int start = dp(help != null && help.getVisibility() == VISIBLE ? 104 : 16);
        LayoutParams statusParams = (LayoutParams) status.getLayoutParams();
        // Some older head units ignore relative margins unless the host opted in to RTL.
        statusParams.setMargins(start,0,dp(SWITCH_END),0);
        statusParams.setMarginStart(start);
        statusParams.setMarginEnd(dp(SWITCH_END));
        statusParams.topMargin = statusParams.bottomMargin = dp(shallow ? 1 : 8);
        int statusInset = dp(shallow ? 1 : 3);
        status.setPadding(dp(14), statusInset, dp(14), statusInset);
        status.setMinHeight(dp(besideSwitch ? 30 : shallow ? 56 : 48));
        int labelInset = dp(inline ? 1 : shallow ? 2 : 5);
        title.setIncludeFontPadding(!shallow);
        hint.setIncludeFontPadding(!shallow);
        int textEdge = dp(inline ? 4 : 16);
        title.setPadding(textEdge, labelInset, textEdge, labelInset);
        hint.setPadding(textEdge, labelInset, textEdge, labelInset);
        status.setTextSize(small ? 14 : compact ? 16 : 18);
        scroll.setPaddingRelative(gutter, 0, end, 0);
        int size = low ? 0 : compact ? Math.min(96, Math.max(48, h / 5)) : Math.min(184, h / 4);
        icon.getLayoutParams().width = icon.getLayoutParams().height = dp(size);
        int promptSize = inline && panelWidth < dp(420) ? 13 : 14;
        title.setTextSize(inline ? promptSize : small ? 17 : compact ? 20 : 24);
        hint.setTextSize(small ? promptSize : compact ? 16 : 18);
        retry.setTextSize(compact ? 16 : 18);
        retry.setMinHeight(dp(compact ? 48 : 60));
        retry.getLayoutParams().height = WRAP_CONTENT;
        retry.getLayoutParams().width = Math.min(dp(260), panelWidth);
        ((MarginLayoutParams) title.getLayoutParams()).topMargin = dp(low ? 0 : compact ? 6 : 12);
        ((MarginLayoutParams) hint.getLayoutParams()).topMargin = inline ? 0 : dp(compact ? 4 : 8);
        fitPrompt(panelWidth);
        ((MarginLayoutParams) retry.getLayoutParams()).topMargin = dp(compact ? 6 : 12);
        // Spread just the three dock targets on ultra-wide windows.
        // Keep the prompt column at its existing reading width.
        boolean wide = width >= dp(840) && width >= 2.2f * height;
        int dockWidth = wide ? Math.max(dp(1080), Math.min(dp(1620), width * 2 / 3)) : dp(1080);
        int edge = Math.max(dp(w < 420 ? 4 : 12), (width - dockWidth) / 2);
        int tile = (width - 2 * edge) / 3;
        int art = small ? 0 : dp(compact ? 30 : 46);
        int inset = dp(shallow ? 1 : 4);
        dock.setPadding(edge, inset, edge, inset);
        for (int i = 0; i < dock.getChildCount(); i++) {
            if (!(dock.getChildAt(i) instanceof LinearLayout)) continue;
            LinearLayout card = (LinearLayout) dock.getChildAt(i);
            card.setMinimumHeight(dp(small ? 48 : compact ? 64 : 90));
            card.setPadding(dp(2), dp(2), dp(2), dp(2));
            for (int j = 0; j < card.getChildCount(); j++) {
                View child = card.getChildAt(j);
                if (child instanceof ImageView) {
                    child.getLayoutParams().width = child.getLayoutParams().height = art;
                } else if (child instanceof TextView) {
                    TextView label = (TextView) child;
                    label.setTextSize(tile < dp(136) || low ? 15 : compact ? 17 : 19);
                    ((MarginLayoutParams) label.getLayoutParams()).topMargin = art == 0 ? 0 : dp(2);
                }
            }
        }
    }

    // Some 320dpi head units only leave 132dp after the OS bar. Reserve a
    // single row for the two short labels while the retry button is absent.
    // Restore the XML constraints on every return to a regular connection page.
    private void fitPrompt(int panelWidth) {
        if (!(title.getLayoutParams() instanceof RelativeLayout.LayoutParams) ||
                !(hint.getLayoutParams() instanceof RelativeLayout.LayoutParams)) return;
        RelativeLayout.LayoutParams a = (RelativeLayout.LayoutParams)title.getLayoutParams();
        RelativeLayout.LayoutParams b = (RelativeLayout.LayoutParams)hint.getLayoutParams();
        // The connection state may replace either label without resizing the
        // window. Keep a common minimum for the short prompts and let longer
        // text grow inside the existing scroller without a second measurement.
        a.height = b.height = WRAP_CONTENT;
        int minimum = inline ? dp(48) : 0;
        title.setMinimumHeight(minimum);
        hint.setMinimumHeight(minimum);
        if (inline) {
            View parent = (View)title.getParent();
            int room = panelWidth - dp(8) - parent.getPaddingLeft() - parent.getPaddingRight();
            a.width = room * 38 / 100;
            b.width = room - a.width;
            a.removeRule(RelativeLayout.CENTER_HORIZONTAL);
            b.removeRule(RelativeLayout.CENTER_HORIZONTAL);
            a.addRule(RelativeLayout.ALIGN_PARENT_START);
            b.addRule(RelativeLayout.ALIGN_PARENT_END);
            b.addRule(RelativeLayout.BELOW, ICON);
        } else {
            a.width = b.width = WRAP_CONTENT;
            a.removeRule(RelativeLayout.ALIGN_PARENT_START);
            b.removeRule(RelativeLayout.ALIGN_PARENT_END);
            a.addRule(RelativeLayout.CENTER_HORIZONTAL);
            b.addRule(RelativeLayout.CENTER_HORIZONTAL);
            b.addRule(RelativeLayout.BELOW, TITLE);
        }
        title.requestLayout();
        hint.requestLayout();
    }

    /** Common title in the Help page, right-hand settings pane and IP entry. */
    public static void title(View page) {
        if (page == null) return;
        View status = page.findViewById(STATUS);
        if (status != null && status.getParent() instanceof ConnectLayout) {
            ConnectLayout active = (ConnectLayout) status.getParent();
            active.frames();
            active.width = 0;
            active.requestLayout();
            return;
        }
        View theme = page.findViewById(THEME);
        if (!(theme instanceof TextView) || !(theme.getParent() instanceof RelativeLayout)) return;
        RelativeLayout row = (RelativeLayout) theme.getParent();
        View back = row.findViewById(BACK), caption = row.findViewById(CAPTION);
        if (back == null || !(caption instanceof TextView) || back.getParent() != row
                || caption.getParent() != row) return;
        if (row.getParent() instanceof Header) {
            ((Header) row.getParent()).reset();
            return;
        }
        if (!(row.getParent() instanceof RelativeLayout)) return;
        RelativeLayout host = (RelativeLayout) row.getParent();
        int pos = host.indexOfChild(row);
        host.removeView(row);
        host.addView(new Header(row, back, (TextView) caption, (TextView) theme), pos,
                new RelativeLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
    }

    private static final class Header extends FrameLayout {
        final View back;
        final TextView theme, caption;
        int width;
        float density, scale;

        Header(RelativeLayout row, View back, TextView caption, TextView theme) {
            super(row.getContext());
            this.back = back;
            this.caption = caption;
            this.theme = theme;
            addView(row, new FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
            caption.setSingleLine(false);
            RelativeLayout.LayoutParams p = new RelativeLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT);
            p.addRule(RelativeLayout.RIGHT_OF, BACK);
            p.addRule(RelativeLayout.LEFT_OF, THEME);
            p.addRule(RelativeLayout.CENTER_VERTICAL);
            caption.setLayoutParams(p);
            reset();
        }

        void reset() {
            wrap(theme);
            width = 0; // n8.m resets the typography on a day/night change.
            requestLayout();
        }

        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws);
            float d = getResources().getDisplayMetrics().density;
            float font = getResources().getConfiguration().fontScale;
            if (w > 0 && (w != width || density != d || scale != font)) {
                width = w;
                density = d;
                scale = font;
                // Width is the title's actual pane, not the full display.
                // A second row below the phone switch could consume 124 of
                // the 132dp available on a 920x264 high-density window.
                boolean tight = w < (440 + Math.max(0, font - 1) * 150) * d;
                boolean below = tight && (w < 340 * d || font > 1.5f);
                boolean compact = tight && !below;
                boolean narrow = w <= 320 * d || compact || (below && font > 1.2f);
                int edge = Math.round((narrow ? 3 : 8) * d);
                int reserve = below ? 0 : Math.round(SWITCH_END * d);
                int top = Math.round((below ? SWITCH_BOTTOM : 10) * d);
                setPadding(getLayoutDirection() == LAYOUT_DIRECTION_RTL ? reserve : 0,
                        top, getLayoutDirection() == LAYOUT_DIRECTION_RTL ? 0 : reserve, edge);
                int size = Math.round(48 * d);
                RelativeLayout.LayoutParams left = (RelativeLayout.LayoutParams) back.getLayoutParams();
                left.height = left.width = size;
                left.leftMargin = edge;
                back.setMinimumHeight(size);
                theme.setMinimumHeight(size);
                theme.setMinimumWidth(size);
                theme.setTextSize(narrow ? 14 : 16);
                theme.setPadding(edge, Math.round(4 * d), edge, Math.round(4 * d));
                theme.setMaxWidth(Math.max(size, (w - reserve - size - 4 * edge) / 2));
                ((MarginLayoutParams) theme.getLayoutParams()).rightMargin = edge;
                caption.setTextSize(narrow ? 15 : below ? 17 : 20);
                caption.setPadding(edge, 0, edge, 0);
            }
            super.onMeasure(ws, hs);
        }
    }

    /** The original help list has fixed side gutters and a fixed 96dp row. */
    public static void help(View page) {
        if (!(page instanceof RelativeLayout)) return;
        title(page);
        RelativeLayout root = (RelativeLayout) page;
        View link = root.findViewById(HELP_ITEM);
        TextView label = root.findViewById(HELP_LABEL);
        if (link == null || label == null || !(link.getParent() instanceof LinearLayout)) return;
        LinearLayout row = (LinearLayout) link.getParent();
        if (!(row.getParent() instanceof LinearLayout)) return;
        LinearLayout body = (LinearLayout) row.getParent();
        if (body.getParent() != root || body.getChildCount() == 0) return;
        float d = root.getResources().getDisplayMetrics().density;
        int gutter = Math.round(12 * d);
        if (body.getChildAt(0) instanceof TextView) {
            TextView heading = (TextView) body.getChildAt(0);
            heading.setPadding(2 * gutter, gutter, gutter, gutter);
            heading.setTextSize(18);
        }
        for (int i = 0; i < row.getChildCount(); i++) {
            View child = row.getChildAt(i);
            if (child instanceof FrameLayout) {
                child.getLayoutParams().width = gutter;
                child.getLayoutParams().height = 1;
            }
        }
        link.getLayoutParams().width = 0;
        link.getLayoutParams().height = WRAP_CONTENT;
        label.setMinHeight(Math.round(48 * d));
        label.setTextSize(18);
        label.setPadding(gutter, gutter, Math.round(60 * d), gutter);
        ScrollView list = new ScrollView(root.getContext());
        ViewGroup.LayoutParams existing = body.getLayoutParams();
        root.removeView(body);
        root.addView(list, existing);
        list.addView(body, new FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
    }
}
