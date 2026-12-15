package com.carmore.carlife;

import android.content.Context;
import android.text.TextUtils;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={24,27,34}, manifest=Config.NONE, qualifiers="mdpi")
public class SettingsMenuTest {
    // Original l42 navigation order, including hidden About and the old capabilities page.
    private static final int[] NAV = {0x7f0a01bf, 0x7f0a01c7, 0x7f0a01c4, 0x7f0a01c5,
            0x7f0a01bc, 0x7f0a01c2, 0x7f0a01bb, 0x7f0a01bd};
    private static final int[] PAGES = {0x7f0a00c2, 0x7f0a00c8, 0x7f0a00c5, 0x7f0a00c6,
            0x7f0a00c0, 0x7f0a00c4, 0x7f0a00bf, 0x7f0a00c1};
    private final View[] nav = new View[8], pages = new View[8];
    private Context context;
    private LinearLayout root, sidebar, details, connection, caps, card, direct;
    private View before, after, save;
    private TextView title, name, manual;
    private int selections, edits, saves;

    private LinearLayout group(LinearLayout parent, int id) {
        LinearLayout row = new LinearLayout(context);
        row.setId(id);
        row.setOrientation(LinearLayout.VERTICAL);
        parent.addView(row, -1, -2);
        return row;
    }

    private TextView label(LinearLayout parent, int id, String text) {
        TextView view = new TextView(context);
        view.setId(id);
        view.setText(text);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        parent.addView(view, -2, -2);
        return view;
    }

    @Before public void createSettings() {
        context = RuntimeEnvironment.getApplication();
        root = new LinearLayout(context);
        sidebar = group(root, View.NO_ID);
        details = group(root, View.NO_ID);
        for (int i=0; i<nav.length; i++) {
            nav[i] = group(sidebar, NAV[i]);
            pages[i] = group(details, PAGES[i]);
            if (i != 0) pages[i].setVisibility(View.GONE);
        }
        nav[6].setVisibility(View.GONE);
        // CarMoreDiagnostics.bindSettings inserts Save after the capabilities tab.
        save = group(sidebar, 0x7f0a01c3);
        save.setOnClickListener(v -> saves++);

        connection = (LinearLayout) pages[0];
        before = new View(context);
        connection.addView(before);
        direct = group(connection, 0x7f0a00dc);
        direct.setVisibility(View.GONE);
        label(direct, 0x7f0a00dd, "原直连名称");
        after = new View(context);
        connection.addView(after);

        caps = (LinearLayout) pages[7];
        label(caps, 0x7f0a00cb, "重新检测");
        card = group(caps, 0x7f0a0074);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setMinimumHeight(60);
        card.setOnClickListener(v -> selections++);
        LinearLayout labels = group(card, View.NO_ID);
        labels.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        title = label(labels, View.NO_ID, "手机端蓝牙名称");
        name = label(labels, 0x7f0a0076, "家人共用的安卓手机蓝牙名称");
        manual = label(card, 0x7f0a0075, "手动输入");
        manual.setOnClickListener(v -> edits++);
    }

    @Test public void removesOnlyCapabilitiesAndKeepsSaveAndHiddenAbout() {
        View[] expectedNav = nav.clone(), expectedPages = pages.clone();
        expectedNav[7] = expectedPages[7] = null;
        assertSame(card, SettingsMenu.merge(root, nav, pages));
        assertArrayEquals(expectedNav, nav);
        assertArrayEquals(expectedPages, pages);
        assertNull(root.findViewById(NAV[7]));
        assertNull(root.findViewById(PAGES[7]));
        assertNull(root.findViewById(0x7f0a00cb));
        assertEquals(8, sidebar.getChildCount());
        assertEquals(7, details.getChildCount());
        for (int i=0; i<7; i++) {
            assertSame(nav[i], sidebar.getChildAt(i));
            assertSame(pages[i], details.getChildAt(i));
        }
        assertEquals(View.GONE, nav[6].getVisibility());
        assertEquals(View.GONE, pages[6].getVisibility());
        assertSame(save, sidebar.getChildAt(7));
        assertEquals(View.VISIBLE, save.getVisibility());
        assertTrue(save.performClick());
        assertEquals(1, saves);
    }

    @Test public void movesOriginalNameControlsAndPreservesListenersAndPosition() {
        assertSame(card, SettingsMenu.merge(root, nav, pages));
        assertEquals(3, connection.getChildCount());
        assertSame(before, connection.getChildAt(0));
        assertSame(card, connection.getChildAt(1));
        assertSame(after, connection.getChildAt(2));
        assertNull(root.findViewById(0x7f0a00dc));
        assertNull(root.findViewById(0x7f0a00dd));
        assertSame(name, connection.findViewById(0x7f0a0076));
        assertSame(manual, connection.findViewById(0x7f0a0075));
        assertEquals("家人共用的安卓手机蓝牙名称", name.getText().toString());
        assertEquals(View.VISIBLE, card.getVisibility());
        assertTrue(card.performClick());
        assertTrue(manual.performClick());
        assertEquals(1, selections);
        assertEquals(1, edits);
    }

    @Test @Config(qualifiers="hdpi")
    public void nameAndTitleCanWrapAndControlsMeetMinimumDp() {
        direct.setVisibility(View.VISIBLE);
        assertSame(card, SettingsMenu.merge(root, nav, pages));
        float density = context.getResources().getDisplayMetrics().density;
        assertTrue(card.getMinimumHeight() >= Math.round(72 * density));
        assertTrue(manual.getMinimumHeight() >= Math.round(48 * density));
        for (TextView label : new TextView[]{title, name}) {
            assertNull(label.getEllipsize());
            assertTrue(label.getMaxLines() > 1);
        }
    }

    @Test public void bindingTwiceKeepsOneCardAndOneSaveEntry() {
        SettingsMenu.merge(root, nav, pages);
        SettingsMenu.merge(root, nav, pages);
        assertEquals(3, connection.getChildCount());
        assertSame(card, connection.getChildAt(1));
        assertEquals(8, sidebar.getChildCount());
        assertSame(save, sidebar.getChildAt(7));
        assertNull(nav[7]);
        assertNull(pages[7]);
        assertTrue(manual.performClick());
        assertEquals(1, edits);
    }

    @Test public void incompleteLayoutsLeaveOriginalMenuAndBindingsIntact() {
        View[] originalNav = nav.clone(), originalPages = pages.clone();
        for (View missing : new View[]{direct, card, manual, name, nav[7], pages[7]}) {
            int id = missing.getId();
            missing.setId(View.NO_ID);
            assertNull("Missing " + Integer.toHexString(id), SettingsMenu.merge(root, nav, pages));
            assertArrayEquals(originalNav, nav);
            assertArrayEquals(originalPages, pages);
            assertSame(sidebar, nav[7].getParent());
            assertSame(details, pages[7].getParent());
            assertSame(caps, card.getParent());
            assertSame(direct, connection.getChildAt(1));
            assertSame(save, sidebar.getChildAt(8));
            missing.setId(id);
        }
    }
}
