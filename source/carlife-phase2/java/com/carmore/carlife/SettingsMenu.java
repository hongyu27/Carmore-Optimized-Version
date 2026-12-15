package com.carmore.carlife;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

/** U002. Run after the 116 log action has used the old tab as its insertion point. */
public final class SettingsMenu {
    private static final int CAPS = 7;
    private SettingsMenu() {}

    private static void wrap(View view) {
        if (view instanceof TextView) {
            TextView text = (TextView) view;
            text.setSingleLine(false);
            text.setMaxLines(Integer.MAX_VALUE);
            text.setEllipsize(null);
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) wrap(group.getChildAt(i));
        }
    }

    // Keep the phone selector, its manual-input listener and the original preference binding.
    // If any required ID changes, leave the original menu usable.
    public static View merge(View root, View[] nav, View[] pages) {
        if (root == null || nav == null || pages == null || nav.length <= CAPS ||
                pages.length <= CAPS || pages[0] == null) return null;
        View tab = nav[CAPS], old = pages[CAPS];
        if (tab == null || old == null || root.findViewById(0x7f0a01bd) != tab ||
                root.findViewById(0x7f0a00c1) != old || root.findViewById(0x7f0a00c2) != pages[0] ||
                !(tab.getParent() instanceof ViewGroup) || !(old.getParent() instanceof ViewGroup)) return null;

        View direct = pages[0].findViewById(0x7f0a00dc);
        View card = old.findViewById(0x7f0a0074);
        if (direct == null || !(direct.getParent() instanceof ViewGroup) ||
                !(card instanceof ViewGroup) || !(card.getParent() instanceof ViewGroup) ||
                !(card.findViewById(0x7f0a0076) instanceof TextView)) return null;
        View manual = card.findViewById(0x7f0a0075);
        if (!(manual instanceof TextView)) return null;

        ViewGroup container = (ViewGroup) direct.getParent();
        int index = container.indexOfChild(direct);
        ViewGroup.LayoutParams slot = direct.getLayoutParams();
        ((ViewGroup) card.getParent()).removeView(card);
        container.removeView(direct);
        container.addView(card, index, slot);
        wrap(card);
        card.setVisibility(View.VISIBLE);
        card.setMinimumHeight(AudioOptions.dp(card, 72));
        manual.setMinimumHeight(AudioOptions.dp(manual, 48));

        ((ViewGroup) tab.getParent()).removeView(tab);
        ((ViewGroup) old.getParent()).removeView(old);
        // Preserve every other index, including hidden About. w0 already skips empty slots.
        nav[CAPS] = pages[CAPS] = null;
        return card;
    }
}
