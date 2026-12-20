package com.carmore.app;

import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Looper;
import android.text.Layout;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ScrollView;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;

/** Run the actual diagnostic menu and two report screens against the debug Kotlin classes. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28, qualifiers = "zh-rCN-w800dp-h480dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class DiagMatrix {
    private static final int[][] SCREENS = {
        {800,480,160}, {1024,384,160}, {1280,360,160}, {1280,480,160},
        {1920,720,160}, {1920,720,240}, {1920,720,320}, {2560,720,160},
        {800,480,240}, {720,480,320}, {1280,640,320}, {1920,800,320},
        {2560,1080,240}, {3440,1440,320}
    };
    private String scenario;
    private int width, height, tap, buttons, labels, screens;
    private ViewGroup root;

    private static void collect(View v, List<TextView> result) {
        if (v.getVisibility() != View.VISIBLE) return;
        if (v instanceof TextView) result.add((TextView)v);
        if (v instanceof ViewGroup) {
            ViewGroup parent = (ViewGroup)v;
            for (int i = 0; i < parent.getChildCount(); i++) collect(parent.getChildAt(i), result);
        }
    }

    private Button button(String name) {
        List<TextView> all = new ArrayList<>();
        collect(root, all);
        for (TextView v : all) {
            if (v instanceof Button && name.contentEquals(v.getText())) return (Button)v;
        }
        throw new AssertionError(scenario + " missing " + name);
    }

    private void inspect(String title, int expectedActions) {
        root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, width, height);
        List<TextView> all = new ArrayList<>();
        collect(root, all);
        int actions = 0;
        for (TextView v : all) {
            String text = v.getText().toString();
            String name = scenario + " " + title + " " + v.getClass().getSimpleName() + " " + text;
            if (v.isClickable()) {
                actions++;
                assertTrue(name + " below 48dp", v.getWidth() >= tap && v.getHeight() >= tap);
            }
            if (text.isEmpty()) continue;
            labels++;
            Layout layout = v.getLayout();
            assertNotNull(name, layout);
            int availableHeight = v.getHeight() - v.getCompoundPaddingTop() - v.getCompoundPaddingBottom();
            int availableWidth = v.getWidth() - v.getCompoundPaddingLeft() - v.getCompoundPaddingRight();
            assertTrue(name, layout.getLineCount() > 0 && layout.getHeight() <= availableHeight + 1);
            for (int i = 0; i < layout.getLineCount(); i++) {
                assertEquals(name, 0, layout.getEllipsisCount(i));
                assertTrue(name, layout.getLineMax(i) <= availableWidth + 1);
            }
        }
        assertEquals(scenario + " " + title, expectedActions, actions);
        ScrollView page = (ScrollView)root.getChildAt(root.getChildCount() - 1);
        int contentHeight = page.getChildAt(0).getHeight();
        page.scrollTo(0, contentHeight);
        assertEquals(scenario + " bottom", Math.max(contentHeight - height, 0), page.getScrollY());
        page.scrollTo(0, 0);
        buttons += actions;
        screens++;
    }

    private void inspectReport(DiagnosticsActivity activity, String title, String export) throws Exception {
        assertTrue(button(title).performClick());
        HeadUnitCheckSession session = activity.getChecks$enginehost();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (session.getBusy() && System.nanoTime() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(2);
        }
        assertFalse(scenario, session.getBusy());
        assertEquals(title, session.getPage().getTitle());
        assertNotNull(scenario, session.getReport());
        assertFalse(scenario, session.getReport().getSections().isEmpty());
        inspect(title, 3);
        assertTrue(button(export).isEnabled());
        assertTrue(button("重新检查").isEnabled());
        assertTrue(button("返回").performClick());
        assertFalse(session.getVisible());
    }

    private void runOne(int[] size, float font, boolean dark) throws Exception {
        width = size[0];
        height = size[1];
        float density = size[2] / 160f;
        tap = Math.round(48 * density);
        int wd = Math.round(width / density), hd = Math.round(height / density);
        scenario = width + "x" + height + "@" + size[2] + " font " + font + (dark ? " night" : " day");
        RuntimeEnvironment.setQualifiers("zh-rCN-w" + wd + "dp-h" + hd + "dp-land-"
                + (dark ? "night-" : "notnight-") + size[2] + "dpi");
        Class.forName("n8").getDeclaredField("a").set(null, dark ? "dark" : "light");
        ActivityController<DiagnosticsActivity> controller = Robolectric.buildActivity(DiagnosticsActivity.class);
        DiagnosticsActivity activity = controller.get();
        Resources res = activity.getResources();
        Configuration config = new Configuration(res.getConfiguration());
        config.fontScale = font;
        res.updateConfiguration(config, res.getDisplayMetrics());
        controller.setup();
        try {
            assertEquals(wd, res.getConfiguration().screenWidthDp);
            assertEquals(density, res.getDisplayMetrics().density, .001);
            assertEquals(font, res.getConfiguration().fontScale, .001);
            assertEquals(dark, SettingsTheme.INSTANCE.isDark(activity));
            root = (ViewGroup)((ViewGroup)activity.findViewById(android.R.id.content)).getChildAt(0);
            inspect("诊断与日志", 4);
            assertTrue(button("导出 CarPlay 诊断日志").isEnabled());
            inspectReport(activity, "车机配置检查", "导出配置");
            inspectReport(activity, "CarLife 连接检查", "导出结果");
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test public void menuAndReports() throws Exception {
        for (int[] size : SCREENS) {
            for (boolean dark : new boolean[]{false, true}) {
                for (float font : new float[]{1f, 1.5f}) runOne(size, font, dark);
            }
        }
        assertEquals(SCREENS.length * 4 * 3, screens);
        System.out.println("Diagnostics: " + screens + " pages, " + labels + " labels, " + buttons + " actions");
    }
}
