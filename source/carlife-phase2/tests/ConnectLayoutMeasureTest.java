package com.carmore.carlife;

import android.content.Context;
import android.content.res.AssetManager;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RelativeLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import static org.junit.Assert.*;

/** Offline host test. A points to the verified release APK, used only as an XML resource table. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28)
public class ConnectLayoutMeasureTest {
    private static final int[][] SIZES = {
        {800,480}, {1024,600}, {1024,384}, {1280,360}, {1280,480}, {1260,540}, {1280,720},
        {1920,720}, {2560,720}, {1080,960}, {720,480}, {640,384},
        // Reduced window after the system used 48dp on a 320dpi panel.
        {920,264}, {1024,288}, {1280,264}, {1200,328}, {1280,358}, {720,320}, {800,324}, {1280,640}, {1920,800}, {2560,1080}, {3440,1440}, {800,480}
    };
    private String test;
    private int counts, prompts, textChanges, failures, helpStates;

    // Mirror the unmodified CarMorePhoneSwitch shown above this fragment.
    private void outsideSwitch(ViewGroup page, float density, int... ids) {
        int w = page.getWidth();
        boolean compact = page.getHeight() < 400*density || w < 440*density;
        int margin = Math.round((compact ? 8 : 12)*density);
        int button = Math.round(Math.max(92*density, Math.min(132*density, .24f*w)));
        Rect overlay = new Rect(w-margin-button, margin, w-margin,
                margin+Math.round((compact ? 48 : 52)*density));
        for (int id : ids) {
            Rect bounds = box(page,id);
            assertFalse(test+" switch "+overlay+" covers "+Integer.toHexString(id)+" "+
                    bounds, Rect.intersects(overlay,bounds));
        }
    }

    private void waiting(ViewGroup page, int w, int h, float density, boolean confirmation) {
        if (!confirmation) {
            WirelessExit.pause(page.getContext(), "192.168.43.2");
            assertTrue(WirelessPrompt.bind(page, 1));
        } else {
            assertTrue(WirelessExit.offer("192.168.43.2"));
            assertTrue(WirelessPrompt.refresh(page));
        }
        measure(page,w,h);
        TextView label = page.findViewById(0x7f0a00ea);
        assertEquals(confirmation ? "确认连接" : "无线重连", label.getText().toString());
        assertTrue(test, WirelessExit.held());
        assertEquals(test, View.GONE, page.findViewById(0x7f0a01a7).getVisibility());
        Rect hint = box(page,0x7f0a01a9), title = box(page,0x7f0a01a3);
        Rect dock = box(page,0x7f0a019f), status = box(page,0x7f0a0256);
        assertTrue(test + " status left inset " + status, status.left >= Math.round(16*density));
        assertFalse(test + " title/hint overlap " + title + hint, Rect.intersects(title,hint));
        outsideSwitch(page,density,0x7f0a01a3,0x7f0a01a9,0x7f0a0256);
        if (w >= 350*density && h < 180*density) {
            assertEquals(test, title.top, hint.top);
            assertEquals(test, title.height(), hint.height());
        } else assertTrue(test, title.bottom <= hint.top);
        if (w >= 350*density && h >= 132*density) {
            assertTrue(test+" prompt title "+title+" status "+status, title.top >= status.bottom);
            assertTrue(test+" prompt hint "+hint+" behind dock "+dock, hint.bottom <= dock.top);
        }
        checkCard(page,0x7f0a00e9,0x7f0a00ea,Math.round(48*density));
        if (confirmation && w >= 350*density && h < 180*density) {
            // On the same page the short confirmation can be followed by a
            // multiline connection hint while the retry button is still hidden.
            TextView message = page.findViewById(0x7f0a01a9);
            message.setText("请检查手机是否连接到车机热点，打开手机上的 CarLife，然后回到本页点击无线重连。");
            measure(page,w,h);
            assertTrue(test + " changing hint was clipped: " + message.getLayout().getHeight() +
                    " vs " + message.getHeight(), message.getLayout().getHeight() <= message.getHeight());
            assertTrue(test, WirelessPrompt.refresh(page));
            measure(page,w,h);
            assertEquals(test, hint, box(page,0x7f0a01a9));
            textChanges += 2;
        }
        if (confirmation && "1".equals(System.getenv("CHECK_V13"))) {
            TextView decision = page.findViewById(0x7f0a01a3);
            assertEquals(test, "暂不连接", decision.getText().toString());
            assertTrue(test, decision.performClick());
            measure(page,w,h);
            assertEquals(test, "恢复手机请求", decision.getText().toString());
            assertTrue(test, WirelessExit.held());
            assertFalse(test, "确认连接".contentEquals(label.getText()));
            outsideSwitch(page,density,0x7f0a01a3,0x7f0a01a9,0x7f0a0256);
            for (int id : new int[]{0x7f0a01a3, 0x7f0a01a9}) {
                TextView item = page.findViewById(id);
                assertNotNull(test, item.getBackground());
                assertNull(test, item.getEllipsize());
                assertTrue(test + " paused text clipped: " + item.getText(),
                        item.getLayout().getHeight() <= item.getHeight() - item.getPaddingTop() - item.getPaddingBottom());
            }
            assertTrue(test, decision.performClick());
            measure(page,w,h);
            assertTrue(test, WirelessExit.held());
            assertFalse(test, decision.isClickable());
            assertFalse(test, "确认连接".contentEquals(label.getText()));
        }
        if (confirmation) WirelessPrompt.unbind(page);
        prompts++;
    }

    private void retryGuidance(ViewGroup page, int w, int h, float density, boolean available) {
        // Check the failed attempt, loss of the last device and transition
        // back to a short confirmation prompt at the same window size.
        if (available) {
            assertEquals(WirelessExit.RETRY, WirelessExit.press(0));
            assertTrue(WirelessExit.failed());
        } else {
            WirelessExit.network(11);
            assertEquals(0, WirelessExit.retryRemainingMs());
        }
        assertTrue(WirelessPrompt.refresh(page));
        measure(page,w,h);
        TextView title = page.findViewById(0x7f0a01a3);
        TextView hint = page.findViewById(0x7f0a01a9);
        TextView action = page.findViewById(0x7f0a00ea);
        assertEquals(test, available ? "无线重连" : "连接帮助", action.getText().toString());
        assertEquals(test, available ? "未连上手机" : "请从手机发起", title.getText().toString());
        assertTrue(test, hint.getText().toString().contains("CarWith"));
        if (!available) assertTrue(test, hint.getText().toString().contains("确认连接"));
        outsideSwitch(page,density,0x7f0a01a3,0x7f0a01a9,0x7f0a0256);
        for (TextView label : new TextView[]{title,hint}) {
            assertNotNull(test, label.getBackground());
            assertNull(test, label.getEllipsize());
            assertTrue(test+" failure hint clipped", label.getLayout().getHeight()
                    <= label.getHeight() - label.getPaddingTop() - label.getPaddingBottom());
        }
        Rect dock = box(page,0x7f0a019f);
        ScrollView scroll = (ScrollView)page.findViewById(0x7f0a01a6).getParent().getParent();
        assertEquals(test+" old prompt scroll retained", 0, scroll.getScrollY());
        scroll.scrollTo(0,scroll.getChildAt(0).getHeight());
        int position = scroll.getScrollY();
        assertTrue(test, WirelessPrompt.refresh(page));
        page.requestLayout();
        measure(page,w,h);
        assertEquals(test+" identical prompt lost reading position", position, scroll.getScrollY());
        assertTrue(test+" last line behind dock", box(page,0x7f0a01a9).bottom <= dock.top);
        outsideSwitch(page,density,0x7f0a01a9);
        assertEquals(test,dock,box(page,0x7f0a019f));
        checkCard(page,0x7f0a00e9,0x7f0a00ea,Math.round(48*density));
        assertTrue(test,WirelessExit.held());
        if (available) failures++; else helpStates++;
    }

    private static void measure(View root, int width, int height) {
        int ws = View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY);
        int hs = View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY);
        root.measure(ws, hs);
        root.layout(0, 0, width, height);
    }

    private Rect box(ViewGroup root, int id) {
        View v = root.findViewById(id);
        Rect box = new Rect(0, 0, v.getWidth(), v.getHeight());
        root.offsetDescendantRectToMyCoords(v, box);
        assertFalse(test + " empty id " + Integer.toHexString(id), box.isEmpty());
        return box;
    }

    private void checkCard(ViewGroup root, int cardId, int labelId, int target) {
        Rect card = box(root, cardId);
        assertTrue(test + " card size " + card, card.width() >= target && card.height() >= target);
        assertTrue(test + " card outside window " + card,
                new Rect(0, 0, root.getWidth(), root.getHeight()).contains(card));
        if (labelId != 0) {
            Rect label = box(root, labelId);
            assertTrue(test + " label outside card " + card + " " + label, card.contains(label));
            TextView text = root.findViewById(labelId);
            assertTrue(test + " clipped label", text.getLayout().getHeight() <= text.getHeight());
        }
    }

    private void checkDockWidths(ViewGroup page, float density) {
        // Window width, height and expected inset per side, in dp. Resize the
        // same fragment across the aspect-ratio boundary and back to B9560.
        for (int[] size : new int[][]{
                {1280,480,100}, {1920,720,320}, {2560,720,470},
                {1980,900,330}, {1980,902,450}, {1024,600,12}}) {
            int width = Math.round(size[0] * density), height = Math.round(size[1] * density);
            int edge = Math.round(size[2] * density);
            test = width + "×" + height + " density " + density;
            measure(page, width, height);
            Rect usb = box(page, 0x7f0a00ec), hotspot = box(page, 0x7f0a00e9);
            Rect settings = box(page, 0x7f0a00eb);
            assertEquals(test + " left inset", edge, usb.left);
            assertEquals(test + " right inset", edge, width - settings.right);
            assertEquals(test, usb.right, hotspot.left);
            assertEquals(test, hotspot.right, settings.left);
            assertTrue(test, Math.abs(usb.width() - settings.width()) <= 1);
        }
    }

    private void connection(ViewGroup page, int width, int height, float d, String state) {
        final int target = Math.round(d * 48);
        TextView label = page.findViewById(0x7f0a00ea);
        label.setText(state);
        ((TextView)page.findViewById(0x7f0a00ed)).setText("有线重连");
        ((TextView)page.findViewById(0x7f0a01a3)).setText("检测到连接请求");
        TextView instruction = page.findViewById(0x7f0a01a9);
        instruction.setText("无线重连".equals(state) ? WirelessPrompt.HOTSPOT_HINT :
                page.getResources().getString(0x7f12012b));
        ((TextView)page.findViewById(0x7f0a0256)).setText("等待车机确认");
        page.findViewById(0x7f0a01a7).setVisibility(View.VISIBLE);
        measure(page, width, height);
        Rect status = box(page, 0x7f0a0256), dock = box(page, 0x7f0a019f);
        assertTrue(test + " status behind switch " + status, status.right <= width - Math.round(144*d));
        assertNotNull(page.findViewById(0x7f0a0256).getBackground());
        assertNotNull(page.findViewById(0x7f0a01a3).getBackground());
        assertNotNull(page.findViewById(0x7f0a01a9).getBackground());
        Rect body = box(page, 0x7f0a01a6), title = box(page, 0x7f0a01a3);
        Rect hint = box(page, 0x7f0a01a9), retry = box(page, 0x7f0a01a7);
        outsideSwitch(page,d,0x7f0a01a3,0x7f0a01a9,0x7f0a01a7);
        assertTrue(test+" long instruction clipped", instruction.getLayout().getHeight()
                <= hint.height() - instruction.getPaddingTop() - instruction.getPaddingBottom());
        assertTrue(test + " text overlap", title.bottom <= hint.top && hint.bottom <= retry.top);
        View scroll = (View)((View)page.findViewById(0x7f0a01a6).getParent()).getParent();
        assertTrue(scroll instanceof ScrollView);
        Rect window = new Rect(0, 0, scroll.getWidth(), scroll.getHeight());
        page.offsetDescendantRectToMyCoords(scroll, window);
        assertTrue(test + " no room for prompt " + window, window.height() >= target);
        assertTrue(test + " overlap " + window + status + dock,
                status.bottom <= window.top && window.bottom <= dock.top);
        assertTrue(test + " button not scrollable " + body + retry,
                retry.height() >= target && body.contains(retry));
        assertTrue(test + " instructions out of bounds " + hint, body.contains(hint));
        scroll.scrollTo(0,body.height());
        assertTrue(test + " retry hidden after scroll", window.contains(box(page,0x7f0a01a7)));
        outsideSwitch(page,d,0x7f0a01a7);
        scroll.scrollTo(0,0);
        checkCard(page, 0x7f0a00e9, 0x7f0a00ea, target);
        checkCard(page, 0x7f0a00ec, 0x7f0a00ed, target);
        checkCard(page, 0x7f0a00eb, 0, target);
        assertEquals(View.GONE, page.findViewById(0x7f0a00e7).getVisibility());
        // Check the real progress_bar XML as well as the ready/error card.
        View bar = page.findViewById(0x7f0a01a5);
        page.findViewById(0x7f0a01a6).setVisibility(View.GONE);
        bar.setVisibility(View.VISIBLE);
        TextView percent = bar.findViewById(0x7f0a01e8);
        percent.setText("100%");
        measure(page, width, height);
        Rect ring = box(page, 0x7f0a01ee), rate = box(page, 0x7f0a01e8);
        outsideSwitch(page,d,0x7f0a01ee,0x7f0a01e8);
        assertTrue(test + " progress out of bounds " + window + ring + rate,
                window.contains(ring) && window.contains(rate) && ring.bottom <= rate.top);
        assertTrue(test + " clipped percentage", percent.getLayout().getHeight() <= rate.height());
        bar.setVisibility(View.GONE);
        page.findViewById(0x7f0a01a6).setVisibility(View.VISIBLE);
        counts++;
    }

    private void header(ViewGroup root, int width, int height, float d) {
        measure(root, width, height);
        Rect button = box(root, 0x7f0a006d), back = box(root, 0x7f0a0158);
        Rect title = box(root, 0x7f0a0254);
        Rect overlay = new Rect(width - Math.round(144 * d), 0, width, Math.round(64 * d));
        assertFalse(test + " switch/overlap " + button + overlay, Rect.intersects(button, overlay));
        assertFalse(test + " back/overlap " + back + overlay, Rect.intersects(back, overlay));
        assertFalse(test + " title/overlap " + title + button, Rect.intersects(title, button));
        assertFalse(test + " title/back " + title + back, Rect.intersects(title, back));
        for (int id : new int[]{0x7f0a006d,0x7f0a0254}) {
            TextView text = root.findViewById(id);
            assertTrue(test + " clipped heading " + text.getText() + " bottom " + box(root,id).bottom +
                    "/" + height, text.getLayout().getHeight() <= text.getHeight() && box(root,id).bottom <= height);
        }
        assertTrue(test + " too small " + button, button.height() >= Math.round(48*d));
        assertTrue(test + " cropped " + button, button.bottom <= height && button.right <= width);
    }

    @Test public void layouts() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        for (int dpi : new int[]{160, 240, 320}) for (float font : new float[]{1f, 1.3f, 1.5f})
            for (int night : new int[]{Configuration.UI_MODE_NIGHT_NO, Configuration.UI_MODE_NIGHT_YES}) {
                Configuration cfg = new Configuration(app.getResources().getConfiguration());
                cfg.densityDpi = dpi;
                cfg.fontScale = font;
                cfg.uiMode = (cfg.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | night;
                Context c = app.createConfigurationContext(cfg);
                AssetManager.class.getMethod("addAssetPath",String.class).invoke(c.getAssets(),System.getenv("A"));
                LayoutInflater inflater = LayoutInflater.from(c).cloneInContext(c);
                // Use the progress view's XML without running the app's animated Java class.
                inflater.setFactory((name, context, attrs) -> {
                    if (!name.endsWith("LoadingProgressBar")) return null;
                    RelativeLayout bar = new RelativeLayout(context, attrs);
                    LayoutInflater.from(context).inflate(0x7f0d004e, bar);
                    return bar;
                });
                ViewGroup page = (ViewGroup)inflater.inflate(0x7f0d0041, null);
                ViewGroup help = (ViewGroup)inflater.inflate(0x7f0d003c, null);
                ViewGroup common = (ViewGroup)inflater.inflate(0x7f0d001d, null);
                ConnectLayout.page(page);
                ConnectLayout.page(page);
                ConnectLayout.help(help);
                ConnectLayout.help(help);
                float d = c.getResources().getDisplayMetrics().density;
                assertEquals(dpi / 160f, d, .01f);
                checkDockWidths(page, d);
                for (ViewGroup bar : new ViewGroup[]{common, help}) {
                    ((TextView)bar.findViewById(0x7f0a006d)).setText("主题 · 跟随系统");
                    ((TextView)bar.findViewById(0x7f0a0254)).setText("连接帮助");
                    ConnectLayout.title(bar);
                    ConnectLayout.title(bar);
                }
                for (int[] pair : SIZES) {
                    int w = pair[0], h = pair[1];
                    test = w + "×" + h + " " + dpi + "dpi x" + font + " " + night;
                    connection(page, w, h, d, "无线重连");
                    connection(page, w, h, d, "确认连接");
                    waiting(page,w,h,d,false);
                    retryGuidance(page,w,h,d,true);
                    retryGuidance(page,w,h,d,false);
                    waiting(page,w,h,d,true);
                    header(help, w, h, d);
                    View list = (View)help.findViewById(0x7f0a0148).getParent().getParent().getParent();
                    assertTrue(test + " help list hidden " + list.getHeight(), list instanceof ScrollView
                            && list.getTop() >= box(help, 0x7f0a006d).bottom && list.getHeight() >= Math.round(48*d));
                    assertTrue(test + " help link too small", box(help, 0x7f0a0148).height() >= Math.round(48*d));
                    header(common, Math.round(Math.max(200*d, w-220*d)), h, d);
                }
            }
        System.out.println("Measured connection page states: " + counts + ", actual wireless prompts: " + prompts + ", failed retries: " + failures + ", no-address help: " + helpStates + ", short/long changes: " + textChanges);
    }
}
