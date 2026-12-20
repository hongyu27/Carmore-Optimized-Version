package com.carmore.carlife;

import android.content.Context;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Reflow the existing 116 phone picker. Its two full-size transparent buttons
 * remain on their original cards, with their original listeners and state. */
public final class HomeLayout extends ScrollView {
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final int FILL = ViewGroup.LayoutParams.MATCH_PARENT;
    private int lastWidth, lastHeight;
    private float density, fontScale;
    private CharSequence helpTitle;

    public HomeLayout(Context context) {
        super(context);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        // The host already lays out inside its system bars. Use the parent's
        // viewport, never the panel's physical size or a second inset estimate.
        int width = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
        int height = MeasureSpec.getSize(heightSpec) - getPaddingTop() - getPaddingBottom();
        DisplayMetrics dm = getResources().getDisplayMetrics();
        float scale = getResources().getConfiguration().fontScale;
        if (width > 0 && height > 0 && dm.density > 0 && getChildCount() == 1 &&
                (lastWidth != width || lastHeight != height ||
                        dm.density != density || scale != fontScale)) {
            density = dm.density;
            fontScale = scale;
            lastWidth = width;
            lastHeight = height;
            fit(width, height);
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    private int dp(int value) { return Math.round(value * density); }

    private static LinearLayout.LayoutParams params(View view) {
        return (LinearLayout.LayoutParams) view.getLayoutParams();
    }

    private static boolean cardShape(View view) {
        if (!(view instanceof FrameLayout)) return false;
        FrameLayout card = (FrameLayout) view;
        if (!(card.getChildAt(0) instanceof LinearLayout) ||
                !(card.getChildAt(1) instanceof Button)) return false;
        LinearLayout inner = (LinearLayout) card.getChildAt(0);
        return inner.getChildCount() == 6 && inner.getChildAt(0) instanceof ImageView &&
                inner.getChildAt(1) instanceof TextView && inner.getChildAt(2) instanceof TextView &&
                inner.getChildAt(3) instanceof TextView &&
                (inner.getChildAt(4) instanceof TextView) != (inner.getChildAt(5) instanceof TextView);
    }

    private void fit(int width, int height) {
        if (!(getChildAt(0) instanceof LinearLayout)) return;
        LinearLayout root = (LinearLayout) getChildAt(0);
        if (!(root.getChildAt(0) instanceof LinearLayout)) return;
        LinearLayout body = (LinearLayout) root.getChildAt(0);
        if (!(body.getChildAt(0) instanceof LinearLayout) ||
                !(body.getChildAt(1) instanceof TextView) ||
                !(body.getChildAt(2) instanceof LinearLayout) ||
                !(body.getChildAt(3) instanceof TextView) ||
                !(body.getChildAt(4) instanceof Button)) return;
        LinearLayout header = (LinearLayout) body.getChildAt(0);
        LinearLayout cards = (LinearLayout) body.getChildAt(2);
        if (!(header.getChildAt(0) instanceof LinearLayout) ||
                !(header.getChildAt(1) instanceof Button) ||
                !cardShape(cards.getChildAt(0)) || !cardShape(cards.getChildAt(1))) return;
        LinearLayout brand = (LinearLayout) header.getChildAt(0);
        if (!(brand.getChildAt(0) instanceof ImageView) ||
                !(brand.getChildAt(1) instanceof TextView)) return;

        // A 1024x600 screen at 320 dpi can leave only 512x252 dp. Stacking
        // there puts the Android choice below the fold even at normal scale.
        boolean narrow = width < dp(600);
        boolean stack = narrow && (width < dp(480) || width <= height);
        boolean wide = width >= dp(840) && width >= 2.2f * height;
        float room = height / density / Math.max(1f, fontScale);
        boolean compact = narrow || room < 520;
        boolean shortWindow = room < (narrow ? 400 : 340);
        int side = Math.min(width / 12, dp(narrow ? 8 : compact ? 12 : 24));
        int top = dp(shortWindow ? 5 : compact ? 10 : 20);
        // Expand the centered picker on ultrawide panels without shrinking it
        // on smaller ones or stretching each card beyond half of 1920 dp.
        int maxContent = wide ? Math.max(dp(1360), Math.min(dp(1920), width * 4 / 5)) : dp(1040);
        int content = Math.min(width - 2 * side, maxContent);
        root.setPadding(side, top, side, top);
        params(body).width = content;
        body.requestLayout();
        fitHeader(header, brand, (Button) header.getChildAt(1), content, compact, shortWindow);

        TextView instruction = (TextView) body.getChildAt(1);
        instruction.setVisibility(shortWindow ? GONE : VISIBLE);
        instruction.setTextSize(compact ? 16 : 18);
        instruction.setPadding(0, dp(compact ? 2 : 8), 0, dp(compact ? 8 : 20));
        TextView status = (TextView) body.getChildAt(3);
        status.setTextSize(compact ? 14 : 15);
        status.setPadding(0, dp(compact ? 6 : 16), 0, dp(compact ? 4 : 10));
        Button disconnect = (Button) body.getChildAt(4);
        disconnect.setMinHeight(dp(compact ? 48 : 56));
        disconnect.setTextSize(compact ? 16 : 20);
        params(disconnect).height = WRAP;
        disconnect.setSingleLine(false);

        cards.setOrientation(stack ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        params(cards).height = WRAP;
        params(cards).topMargin = shortWindow ? dp(6) : 0;
        int gap = dp(narrow ? 8 : compact ? 12 : 20);
        int commonHeight = 0;
        for (int i = 0; i < 2; i++) {
            FrameLayout card = (FrameLayout) cards.getChildAt(i);
            LinearLayout.LayoutParams frame = params(card);
            frame.width = stack ? FILL : (content - gap) / 2;
            frame.height = stack ? WRAP : FILL;
            frame.weight = 0;
            frame.setMargins(!stack && i == 1 ? gap : 0, stack && i == 1 ? gap : 0, 0, 0);
            card.setMinimumHeight(dp(compact ? 64 : 340));
            LinearLayout inner = (LinearLayout) card.getChildAt(0);
            // A weighted spacer in a stacked card can consume all the remaining
            // height of a fillViewport pass and leave the second card at zero.
            inner.getLayoutParams().height = stack ? WRAP : FILL;
            boolean raised = inner.getChildAt(4) instanceof TextView;
            params(inner.getChildAt(raised ? 5 : 4)).weight = stack ? 0 : 1;
            inner.requestLayout();
            int x = dp(narrow ? 8 : compact ? 12 : 24), y = dp(shortWindow ? 6 : compact ? 10 : 20);
            inner.setPadding(x, y, x, y);
            View art = inner.getChildAt(0);
            int iconHeight = dp(compact ? 40 : 64);
            params(art).width = iconHeight * 7 / 8;
            params(art).height = iconHeight;
            art.setVisibility(shortWindow ? GONE : VISIBLE);
            TextView title = (TextView) inner.getChildAt(1);
            title.setTextSize(compact ? 22 : 28);
            title.setPadding(0, dp(shortWindow ? 0 : compact ? 4 : 10), 0, dp(compact ? 3 : 8));
            TextView note = (TextView) inner.getChildAt(raised ? 3 : 2);
            note.setTextSize(compact ? 15 : 16);
            TextView models = (TextView) inner.getChildAt(raised ? 4 : 3);
            models.setTextSize(compact ? 14 : 15);
            models.setPadding(0, dp(compact ? 3 : 8), 0, 0);
            TextView action = (TextView) inner.getChildAt(raised ? 2 : 5);
            action.setTextSize(compact ? 16 : 17);
            action.setMinHeight(dp(compact ? 48 : 56));
            params(action).height = WRAP;
            params(action).topMargin = dp(shortWindow ? 3 : compact ? 6 : 16);
            params(action).bottomMargin = dp(shortWindow ? 3 : 0);
            art.requestLayout();
            action.requestLayout();
            card.requestLayout();
            if (!stack) {
                inner.measure(MeasureSpec.makeMeasureSpec(frame.width, MeasureSpec.EXACTLY),
                        MeasureSpec.UNSPECIFIED);
                commonHeight = Math.max(commonHeight, Math.max(card.getMinimumHeight(),
                        inner.getMeasuredHeight()));
            }
        }
        // Keep the pair level while reserving the true text height for both
        // cards. This avoids spending the rest of the viewport on a spacer.
        if (!stack) params(cards).height = commonHeight;

        // In a short window the instruction and art are already hidden. If
        // the pair still overflows, show the existing action below each title
        // and let the complete compatibility notes scroll below it. Both orders
        // have identical total height. The transparent tap targets never move.
        boolean raise = false;
        if (!stack && shortWindow) {
            header.measure(MeasureSpec.makeMeasureSpec(content, MeasureSpec.EXACTLY),
                    MeasureSpec.UNSPECIFIED);
            raise = top + header.getMeasuredHeight() + params(cards).topMargin + commonHeight > height;
        }
        for (int i = 0; i < 2; i++) {
            LinearLayout inner = (LinearLayout) ((FrameLayout) cards.getChildAt(i)).getChildAt(0);
            boolean raised = inner.getChildAt(4) instanceof TextView;
            if (raise == raised) continue;
            if (raise) {
                // Move the note, model list and flexible spacer after the action.
                for (int j = 0; j < 3; j++) inner.bringChildToFront(inner.getChildAt(2));
            } else {
                inner.bringChildToFront(inner.getChildAt(2));
            }
        }
    }

    private void fitHeader(LinearLayout header, LinearLayout brand, Button help,
                           int width, boolean compact, boolean shortWindow) {
        // SettingsEntryInstaller follows the left edge of the help button.
        // Leave room for its theme square, two gaps and the settings label.
        if (helpTitle == null) helpTitle = help.getText();
        boolean narrow = width < dp(480);
        boolean tight = width < dp(340);
        int edge = dp(narrow ? 6 : compact ? 12 : 22);
        int height = dp(compact ? 48 : 56);
        int text = narrow ? 16 : compact ? 17 : 20;
        help.setTextSize(text);
        help.setText(tight ? "帮助" : helpTitle);
        help.setContentDescription(helpTitle);
        help.setMinWidth(dp(48));
        help.setMinimumWidth(dp(48));
        help.setMinHeight(height);
        help.setPadding(edge, dp(4), edge, dp(4));
        help.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED);
        int settings = Math.max(dp(96), (int)Math.ceil(help.getPaint().measureText("设置")) + 2 * edge);
        int controls = help.getMeasuredWidth() + help.getMeasuredHeight() + dp(26) + settings;
        View logo = brand.getChildAt(0);
        int size = dp(compact ? 34 : 44);
        params(logo).width = params(logo).height = size;
        params(logo).rightMargin = dp(compact ? 8 : 14);
        TextView name = (TextView) brand.getChildAt(1);
        name.setTextSize(compact ? 22 : 32);
        int nameWidth = (int)Math.ceil(name.getPaint().measureText(name.getText().toString()));
        boolean separate = width < controls + nameWidth + size + dp(18);
        brand.setVisibility(separate && shortWindow ? GONE : VISIBLE);
        header.setOrientation(separate ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        params(brand).weight = separate ? 0 : 1;
        params(brand).width = separate ? WRAP : 0;
        params(brand).gravity = separate ? Gravity.CENTER_HORIZONTAL : Gravity.CENTER_VERTICAL;
        params(brand).bottomMargin = separate ? dp(6) : 0;
        logo.requestLayout();
        brand.requestLayout();
    }
}
