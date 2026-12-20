package com.carmore.app;

import android.app.Activity;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.content.res.XmlResourceParser;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import java.io.File;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import static org.junit.Assert.*;

/** Check the actual binary manifest and the compiled settings pages separately. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28, qualifiers = "zh-rCN-w800dp-h480dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SettingsLandscapeTest {
    private static final String ANDROID = "http://schemas.android.com/apk/res/android";
    private static final int[][] SCREENS = {
        {800,480,160}, {1024,600,160}, {1024,384,320}, {1280,264,320}, {1280,480,240}, {1280,720,160},
        {1920,720,320}, {2560,720,160}
    };

    @Test public void androidReadsLandscapeFromTheDevelopmentManifest() throws Exception {
        byte[] bytes = Files.readAllBytes(new File(System.getenv("LANDSCAPE_XML")).toPath());
        Class<?> type = Class.forName("android.content.res.XmlBlock");
        Object block = type.getConstructor(byte[].class).newInstance((Object)bytes);
        Map<String,Integer> orientation = new HashMap<>();
        try (XmlResourceParser xml = (XmlResourceParser)type.getMethod("newParser").invoke(block)) {
            while (xml.next() != XmlResourceParser.END_DOCUMENT) {
                if (xml.getEventType() != XmlResourceParser.START_TAG || !"activity".equals(xml.getName())) continue;
                if (xml.getAttributeValue(ANDROID, "screenOrientation") == null) continue;
                orientation.put(xml.getAttributeValue(ANDROID, "name"),
                        xml.getAttributeIntValue(ANDROID,"screenOrientation",-1));
            }
        } finally {
            type.getMethod("close").invoke(block);
        }
        assertEquals(8, orientation.size());
        for (String name : new String[]{"com.unifiedconnect.app.UnifiedMainActivity",
                "com.unifiedconnect.app.AboutActivity", "com.baidu.carlifevehicle.CarlifeActivity",
                EngineHostActivity.class.getName(), SettingsActivity.class.getName(), TutorialActivity.class.getName(),
                DiagnosticsActivity.class.getName(), WirelessSettingsActivity.class.getName()}) {
            assertEquals(name,Integer.valueOf(0),orientation.get(name));
        }
    }

    private static TextView find(View item, String title) {
        if (item instanceof TextView && title.contentEquals(((TextView)item).getText())) return (TextView)item;
        if (item instanceof ViewGroup) {
            ViewGroup group = (ViewGroup)item;
            for (int i=0; i<group.getChildCount(); i++) {
                TextView candidate = find(group.getChildAt(i),title);
                if (candidate != null) return candidate;
            }
        }
        return null;
    }

    private static void measure(ViewGroup root, int w, int h, String title) {
        root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
        root.layout(0,0,w,h);
        TextView heading = find(root,title);
        assertNotNull(title,heading);
        assertTrue(title,heading.getWidth()>0 && heading.getHeight()>0 && heading.getWidth() <= w);
        assertTrue(title,heading.getLayout().getHeight() <= heading.getHeight());
        assertTrue(title,root.getChildAt(0) instanceof ScrollView);
        assertEquals(title,h,root.getChildAt(0).getHeight());
    }

    private static <T extends Activity> void check(Class<T> type, int[] size, float scale, String title) {
        float density = size[2]/160f;
        RuntimeEnvironment.setQualifiers("zh-rCN-w"+Math.round(size[0]/density)+"dp-h"+
                Math.round(size[1]/density)+"dp-land-"+size[2]+"dpi");
        ActivityController<T> controller = Robolectric.buildActivity(type);
        T page = controller.get();
        Resources res = page.getResources();
        Configuration config = new Configuration(res.getConfiguration());
        config.fontScale = scale;
        res.updateConfiguration(config,res.getDisplayMetrics());
        controller.create();
        try {
            assertEquals(Configuration.ORIENTATION_LANDSCAPE, res.getConfiguration().orientation);
            ViewGroup root = (ViewGroup)((ViewGroup)page.findViewById(android.R.id.content)).getChildAt(0);
            measure(root,size[0],size[1],title);
            if (type == SettingsActivity.class) {
                View first = (View)find(root,"启动时进入").getParent();
                assertTrue("First setting ends at " + first.getBottom() + " on " +
                        size[0] + "x" + size[1] + " font " + scale, first.getBottom() <= size[1]);
                for (String entry : new String[]{"启动时进入","无线 CarPlay","显示比例","画质调节",
                        "导航播报时压低音乐","连接教程","诊断与日志","许可与致谢"}) {
                    TextView text = find(root,entry);
                    assertNotNull(entry,text);
                    View card = (View)text.getParent();
                    assertTrue(entry,card.isClickable() && card.getHeight() >= 48*density);
                }
                assertTrue(((View)find(root,"画质调节").getParent()).performClick());
                measure(root,size[0],size[1],"画质调节");
                TextView standard = find(root,"30 帧（默认）"), high = find(root,"60 帧");
                assertNotNull(standard);
                assertNotNull(high);
                assertTrue(standard.isSelected() && !high.isSelected());
                assertEquals(standard.getHeight(), high.getHeight());
                assertTrue(standard.getRight() < high.getLeft());
                for (TextView option : new TextView[]{standard, high}) {
                    assertTrue(option.isClickable() && option.getHeight() >= 48*density);
                    assertTrue(option.getLayout().getHeight() <= option.getHeight()
                            - option.getPaddingTop() - option.getPaddingBottom());
                    for (int line=0; line<option.getLineCount(); line++)
                        assertEquals(0, option.getLayout().getEllipsisCount(line));
                }
                if (size[1] / density <= 170) {
                    // The original Material message padding clipped this confirmation
                    // on a 132dp window with enlarged text.
                    assertTrue(high.performClick());
                    android.app.AlertDialog dialog = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
                    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
                    View panel = dialog.getWindow().getDecorView();
                    TextView prompt = find(panel,"改为 60 帧？下次重连生效。");
                    assertNotNull(prompt);
                    assertTrue(panel.getHeight() <= size[1]);
                    assertTrue(prompt.getHeight() <= ((View)prompt.getParent()).getHeight());
                    assertTrue(dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).getHeight() >= 48*density);
                    dialog.cancel();
                    assertTrue(standard.isSelected() && !high.isSelected());
                }
                ScrollView scroll = (ScrollView)root.getChildAt(0);
                View quality = (View)find(root,"超清").getParent();
                if (size[0] == 1024 && size[1] == 600 && scale == 1f)
                    assertTrue("B9560 last quality card " + quality.getBottom(), quality.getBottom() <= size[1]);
                scroll.scrollTo(0, scroll.getChildAt(0).getHeight());
                assertTrue("Last quality card must be reachable", quality.getBottom() - scroll.getScrollY() <= size[1]);
                page.onBackPressed();
                measure(root,size[0],size[1],"设置");
            }
        } finally { controller.destroy(); }
    }

    @Test public void menuQualityAndSubpagesStayUsableInLandscape() throws Exception {
        Class.forName("n8").getDeclaredField("a").set(null, "light");
        for (int[] size : SCREENS) for (float font : new float[]{1f,1.5f}) {
            check(SettingsActivity.class,size,font,"设置");
            check(TutorialActivity.class,size,font,"连接教程");
            check(WirelessSettingsActivity.class,size,font,"无线 CarPlay");
        }
        System.out.println("Landscape settings: " + (SCREENS.length*2) + " scenarios, " +
                (SCREENS.length*10) + " page measurements including return");
    }
}
