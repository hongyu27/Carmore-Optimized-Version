package com.carmore.carlife;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;

import static com.carmore.carlife.AudioOptions.dp;
import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** Fit the 116 CarLife settings hierarchy. Never replace any actionable view. */
public final class SettingsLayout extends FrameLayout {
    private static final int SETTING = 0x7f0a021c, DETAIL = 0x7f0a01d4;
    private static final int SCAN = 0x7f0a0262, USB_ACTION = 0x7f0a025c;
    private static final int PERMISSION = 0x7f0a01da, KEY_ACTIONS = 0x7f0a0154;
    private static final int BT_EDIT = 0x7f0a0075;
    private int lastWidth, lastHeight;
    private float lastScale, lastDensity;
    private final LinearLayout rail, menu;
    private final View content;
    private final ArrayList<TextView> values = new ArrayList<>();

    private SettingsLayout(LinearLayout rail, LinearLayout menu, View content) {
        super(rail.getContext());
        this.rail = rail;
        this.menu = menu;
        this.content = content;
    }

    public static void bind(View root) {
        if (root == null) return;
        View tab = root.findViewById(SETTING);
        View detail = root.findViewById(DETAIL);
        if (!(tab instanceof TextView) || !(tab.getParent() instanceof LinearLayout)
                || !(detail instanceof ScrollView)) return;
        LinearLayout tabs = (LinearLayout)tab.getParent();
        if (!(tabs.getParent() instanceof LinearLayout)) return;
        LinearLayout rail = (LinearLayout)tabs.getParent();
        View content = ((ScrollView)detail).getChildAt(0);
        if (!(rail.getParent() instanceof LinearLayout) || content == null
                || !(rail.getChildAt(1) instanceof TextView)
                || !(rail.getChildAt(2) instanceof ScrollView)) return;
        View list = ((ScrollView)rail.getChildAt(2)).getChildAt(0);
        if (!(list instanceof LinearLayout)) return;

        View split = (View)rail.getParent();
        if (!(root instanceof FrameLayout) || split.getParent() != root) return;
        FrameLayout host = (FrameLayout)root;
        SettingsLayout layout = new SettingsLayout(rail, (LinearLayout)list, content);
        layout.prepare(content);
        layout.prepare(list);  // includes the original dynamically added SaveMenu
        tabs.getLayoutParams().height = WRAP_CONTENT;
        tab.getLayoutParams().height = WRAP_CONTENT;
        ((TextView)tab).setMinHeight(dp(tab, 48));
        for (int i = 0; i < layout.menu.getChildCount(); i++) {
            View row = layout.menu.getChildAt(i);
            row.getLayoutParams().height = WRAP_CONTENT;
            row.setMinimumHeight(dp(row, 48));
        }
        View scan = root.findViewById(SCAN);
        if (scan != null && scan.getParent() instanceof RelativeLayout)
            deviceRow((View)scan.getParent());
        int position = host.indexOfChild(split);
        ViewGroup.LayoutParams slot = split.getLayoutParams();
        host.removeView(split);
        host.addView(layout,position,slot);
        layout.addView(split,MATCH_PARENT,MATCH_PARENT);
    }

    private static void wrap(TextView text) {
        text.setSingleLine(false);
        text.setHorizontallyScrolling(false);
        text.setMaxLines(Integer.MAX_VALUE);
        text.setEllipsize(null);
    }

    private void prepare(View view) {
        if (view instanceof TextView && !(view instanceof EditText)) {
            TextView text = (TextView)view;
            if (text.getEllipsize() != null || text.getMaxLines() == 1) wrap(text);
            // Some value rows have an extra icon before the caption.
            if (text.getId() == BT_EDIT || text.getMaxWidth() > 0
                    && text.getMaxWidth() < Integer.MAX_VALUE) values.add(text);
            if (text.getId() == BT_EDIT) text.setMinHeight(dp(text, 48));
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup)view;
            if (group.getId() == KEY_ACTIONS) {
                // Four labels share a single scrollable row. Fixed-width actions
                // used to leave zero width for the title on a reduced window.
                for (int i=0; i<group.getChildCount(); i++) {
                    View item = group.getChildAt(i);
                    if (!(item instanceof TextView)
                            || !(item.getLayoutParams() instanceof LinearLayout.LayoutParams)) continue;
                    LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams)item.getLayoutParams();
                    lp.width = 0;
                    lp.weight = 1;
                    int pad = dp(item, 3);
                    item.setPadding(pad, pad, pad, pad);
                    ((TextView)item).setMinHeight(dp(item, 48));
                    ((TextView)item).setGravity(Gravity.CENTER);
                }
            }
            for (int i=0; i<group.getChildCount(); i++) prepare(group.getChildAt(i));
        }
    }

    @Override protected void onMeasure(int ws, int hs) {
        View split = getChildAt(0);
        int width = MeasureSpec.getSize(ws) - split.getPaddingLeft() - split.getPaddingRight();
        int height = MeasureSpec.getSize(hs) - split.getPaddingTop() - split.getPaddingBottom();
        float scale = getResources().getConfiguration().fontScale;
        float density = getResources().getDisplayMetrics().density;
        if (width > 0 && height > 0 && (width != lastWidth || height != lastHeight
                || scale != lastScale || density != lastDensity)) {
            lastWidth = width;
            lastHeight = height;
            lastScale = scale;
            lastDensity = density;
            fit(split, width, height);
        }
        super.onMeasure(ws, hs);
    }

    private void fit(View split, int width, int height) {
        // The split is already inside the usable area. No screen or system-bar subtraction.
        int side = Math.min(dp(split,240), Math.max(dp(split,96), Math.round(width * .26f)));
        boolean narrow = side < dp(split,162);
        boolean shortRail = height < dp(split,370);
        int pad = dp(split,narrow ? 4 : 12);
        int top = dp(split,shortRail ? 4 : 14);
        if (rail.getLayoutParams().width != side) {
            rail.getLayoutParams().width = side;
            rail.requestLayout();
        }
        rail.setPadding(pad,top,pad,top);
        rail.getChildAt(1).setVisibility(shortRail ? View.GONE : View.VISIBLE);
        for (int i=0; i<menu.getChildCount(); i++) {
            View entry = menu.getChildAt(i);
            if (!(entry instanceof LinearLayout)) continue;
            LinearLayout row = (LinearLayout)entry;
            if (!(row.getChildAt(0) instanceof ImageView)
                    || !(row.getChildAt(1) instanceof TextView)) continue;
            row.getChildAt(0).setVisibility(narrow ? View.GONE : View.VISIBLE);
            View label = row.getChildAt(1);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams)label.getLayoutParams();
            int margin = narrow ? 0 : dp(label, 8);
            if (lp.leftMargin != margin) { lp.leftMargin = margin; label.requestLayout(); }
            row.setPadding(pad, dp(row, 5), pad, dp(row, 5));
        }
        int edge = dp(content, width-side < dp(split, 460) ? 6 : 16);
        content.setPadding(edge, top, edge, dp(content, 20));
        int cap = Math.min(dp(content, 160), Math.max(dp(content, 60),
                Math.round((width-side-2*edge-dp(content,48)) * .36f)));
        for (TextView value : values) if (cap != value.getMaxWidth()) value.setMaxWidth(cap);
    }

    // Scan, permission and USB rows. The original scan caption had no constraint
    // at all, and USB rows reserved a fixed 48dp regardless of the action text.
    public static void deviceRow(View view) {
        if (!(view instanceof RelativeLayout)) return;
        RelativeLayout row = (RelativeLayout)view;
        View caption = row.getChildAt(0), action = row.getChildAt(1);
        if (!(caption instanceof LinearLayout) || action == null ||
                !(caption.getLayoutParams() instanceof RelativeLayout.LayoutParams)) return;
        int id = action.getId();
        if (id != SCAN && id != USB_ACTION && id != 0x7f0a01d9) return;
        TextView label = action instanceof TextView ? (TextView)action : action.findViewById(PERMISSION);
        if (label == null) return;
        RelativeLayout.LayoutParams lp = (RelativeLayout.LayoutParams)caption.getLayoutParams();
        lp.addRule(RelativeLayout.ALIGN_PARENT_LEFT);
        lp.addRule(RelativeLayout.LEFT_OF, id);
        lp.rightMargin = dp(row,6);
        caption.setPadding(0,caption.getPaddingTop(),0,caption.getPaddingBottom());
        if (action == label) {
            label.setMinHeight(dp(row,48));
            label.setMinWidth(dp(row,48));
            label.setGravity(Gravity.CENTER);
        }
        label.setMaxWidth(dp(row, id == SCAN ? 100 : 92));
        wrap(label);
    }

    /** Reuse the original key cards, their listeners and bindings when the grid narrows. */
    public static void keys(LinearLayout grid) {
        if (grid == null) return;
        // j0() may populate new cards in the same grid after a key is configured.
        for (int i=0; i<grid.getChildCount(); i++) {
            if (!(grid.getChildAt(i) instanceof LinearLayout)) return;
            LinearLayout row = (LinearLayout)grid.getChildAt(i);
            for (int j=0; j<row.getChildCount(); j++) {
                View card = row.getChildAt(j);
                TextView title = card.findViewById(0x7f0a0173);
                TextView info = card.findViewById(0x7f0a0174);
                if (title != null) wrap(title);
                if (info != null) wrap(info);
            }
        }
        if (!(grid.getParent() instanceof LinearLayout)) return;
        LinearLayout parent = (LinearLayout)grid.getParent();
        int index = parent.indexOfChild(grid);
        ViewGroup.LayoutParams slot = grid.getLayoutParams();
        parent.removeView(grid);
        FrameLayout host = new FrameLayout(grid.getContext()) {
            @Override protected void onMeasure(int ws, int hs) {
                fitKeys((LinearLayout)getChildAt(0), MeasureSpec.getSize(ws));
                super.onMeasure(ws,hs);
            }
        };
        parent.addView(host,index,slot);
        host.addView(grid,MATCH_PARENT,WRAP_CONTENT);
    }

    private static void fitKeys(LinearLayout grid, int width) {
        if (width <= 0 || !(grid.getChildAt(0) instanceof LinearLayout)) return;
        int gap = dp(grid,12);
        int cell = dp(grid, Math.round(152 * Math.max(1f, grid.getResources().getConfiguration().fontScale)));
        int count = Math.max(1, Math.min(6,
                (width-grid.getPaddingLeft()-grid.getPaddingRight()+gap)/(cell+gap)));
        if (((LinearLayout)grid.getChildAt(0)).getWeightSum() == count) return;
        ArrayList<View> cards = new ArrayList<>();
        for (int i=0; i<grid.getChildCount(); i++) {
            if (!(grid.getChildAt(i) instanceof LinearLayout)) return;
            LinearLayout row = (LinearLayout)grid.getChildAt(i);
            for (int j=0; j<row.getChildCount(); j++) cards.add(row.getChildAt(j));
        }
        for (int i=0; i<grid.getChildCount(); i++)
            ((LinearLayout)grid.getChildAt(i)).removeAllViews();
        for (int i=0; i<cards.size(); i++) {
            int line = i/count;
            LinearLayout row = (LinearLayout)grid.getChildAt(line);
            if (row == null) {
                row = new LinearLayout(grid.getContext());
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT);
                lp.topMargin = gap;
                grid.addView(row,lp);
            }
            row.setWeightSum(count);
            View key = cards.get(i);
            LinearLayout.LayoutParams slot = (LinearLayout.LayoutParams)key.getLayoutParams();
            slot.rightMargin = i%count == count-1 ? 0 : gap;
            row.addView(key,slot);
        }
        int lines = (cards.size()+count-1)/count;
        if (lines < grid.getChildCount()) grid.removeViews(lines, grid.getChildCount()-lines);
    }
}
