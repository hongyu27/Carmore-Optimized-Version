package com.carmore.carlife;

import android.content.Context;
import android.content.res.Configuration;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

/** Real Android widgets in the pinned UnifiedMainActivity / rd2 hierarchy.
 * No activity start, private launcher code, car, radio or USB operations. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class HomeLayoutMeasureTest {
    static final int FILL = -1, WRAP = -2;
    final int[][] screens = {
        {800,480}, {800,600}, {960,540}, {1024,384}, {1024,600}, {1024,768},
        {1260,540}, {1280,360}, {1280,480}, {1280,720}, {1280,800}, {1344,576},
        {1440,720}, {1536,640}, {1600,540}, {1920,600}, {1920,720}, {1920,1080},
        {2048,864}, {2560,720}, {540,800}, {360,640}, {320,384},
        {1280,640}, {1920,800}, {2560,1080}, {3440,1440}, {1280,720}
    };
    private Context context;
    private HomeLayout scroll;
    private LinearLayout body, root, header, brand, cards;
    private Button help, disconnect;
    private int clicks, checked;
    private String size;

    private int dp(int n) {
        return Math.round(context.getResources().getDisplayMetrics().density * n);
    }

    private TextView text(String s) {
        TextView v = new TextView(context);
        v.setText(s);
        v.setLineSpacing(dp(3), 1);
        return v;
    }

    private LinearLayout column() {
        LinearLayout v = new LinearLayout(context);
        v.setOrientation(LinearLayout.VERTICAL);
        return v;
    }

    private void build(int dpi, float scale) {
        Context app = RuntimeEnvironment.getApplication();
        Configuration config = new Configuration(app.getResources().getConfiguration());
        config.densityDpi = dpi;
        config.fontScale = scale;
        context = app.createConfigurationContext(config);
        assertEquals(dpi, context.getResources().getDisplayMetrics().densityDpi);
        assertEquals(scale, context.getResources().getConfiguration().fontScale, .001f);
        scroll = new HomeLayout(context);
        scroll.setFillViewport(true);
        root = column();
        root.setGravity(Gravity.CENTER);
        scroll.addView(root, FILL, FILL);
        body = column();
        root.addView(body, dp(1040), WRAP);
        header = new LinearLayout(context);
        brand = new LinearLayout(context);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        brand.addView(new ImageView(context), dp(44), dp(44));
        brand.addView(text("CarMore"), WRAP, WRAP);
        header.addView(brand, new LinearLayout.LayoutParams(0, WRAP, 1f));
        help = new Button(context);
        help.setText("关于与帮助");
        header.addView(help, WRAP, WRAP);
        body.addView(header, FILL, WRAP);
        body.addView(text("请选择您的手机"));
        cards = new LinearLayout(context);
        for (int i = 0; i < 2; i++) {
            FrameLayout card = new FrameLayout(context);
            card.setMinimumHeight(dp(340));
            LinearLayout inner = column();
            inner.setGravity(Gravity.CENTER_HORIZONTAL);
            inner.addView(new ImageView(context), dp(56), dp(64));
            inner.addView(text(i == 0 ? "苹果手机" : "安卓手机"));
            inner.addView(text(i == 0 ? "使用 iPhone 连接" : "适用于以下品牌中支持系统内置手机互联的机型"));
            TextView models = text("小米 / Redmi · OPPO / 一加 / realme\nvivo / iQOO · 荣耀 · 三星");
            if (i == 0) models.setVisibility(View.GONE);
            inner.addView(models);
            inner.addView(new View(context), new LinearLayout.LayoutParams(FILL, 0, 1f));
            inner.addView(text("点击开始连接"), FILL, dp(48));
            card.addView(inner, FILL, FILL);
            Button touch = new Button(context);
            touch.setOnClickListener(view -> clicks++);
            card.addView(touch, FILL, FILL);
            cards.addView(card, new LinearLayout.LayoutParams(0, FILL, 1f));
        }
        body.addView(cards, FILL, dp(340));
        body.addView(text("选择与您的手机对应的卡片"), FILL, WRAP);
        disconnect = new Button(context);
        disconnect.setText("断开并返回手机选择");
        disconnect.setVisibility(View.GONE);
        body.addView(disconnect, WRAP, dp(52));
    }

    private void layout(int w, int h) {
        int exact = View.MeasureSpec.EXACTLY;
        scroll.measure(View.MeasureSpec.makeMeasureSpec(w, exact), View.MeasureSpec.makeMeasureSpec(h, exact));
        scroll.layout(0, 0, w, h);
    }

    private void verify(int w, int h) {
        checked++;
        layout(w, h);
        layout(w, h);
        assertFalse(size, scroll.isLayoutRequested());
        assertTrue(size, body.getLeft() >= 0 && body.getRight() <= w);
        assertTrue(size, help.getWidth() >= dp(48) && help.getHeight() >= dp(48));
        // Mirror SettingsEntryInstaller's left overlay (theme, spacer and settings).
        Button settings = new Button(context);
        settings.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, help.getTextSize());
        settings.setText("设置");
        settings.setPadding(help.getPaddingLeft(), 0, help.getPaddingRight(), 0);
        settings.measure(0, 0);
        int overlayLeft = help.getLeft() - help.getHeight() - dp(18) - settings.getMeasuredWidth();
        assertTrue(size + " left=" + overlayLeft, overlayLeft >= 0);
        if (header.getOrientation() == LinearLayout.HORIZONTAL)
            assertTrue(size, brand.getChildAt(1).getRight() <= overlayLeft);
        boolean stacked = w < dp(480) || (w < dp(600) && w <= h);
        assertEquals(size, stacked ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL,
                cards.getOrientation());
        assertEquals(size, 2, cards.getChildCount());
        for (int i = 0; i < 2; i++) {
            FrameLayout card = (FrameLayout) cards.getChildAt(i);
            assertTrue(size, card.getLeft() >= 0 && card.getRight() <= cards.getWidth());
            LinearLayout inner = (LinearLayout) card.getChildAt(0);
            int previous = 0;
            for (int j = 1; j < inner.getChildCount(); j++) {
                if (!(inner.getChildAt(j) instanceof TextView)) continue;
                TextView copy = (TextView) inner.getChildAt(j);
                if (copy.getVisibility() != View.VISIBLE) continue;
                assertTrue(size + " overlapping text", copy.getTop() >= previous);
                previous = copy.getBottom();
                assertTrue(size + " text " + i + "/" + j,
                        copy.getLineCount() > 0 && copy.getLayout().getHeight() <= copy.getHeight());
                assertTrue(size, copy.getLeft() >= 0 && copy.getRight() <= inner.getWidth());
            }
            View action = inner.getChildAt(5) instanceof TextView ? inner.getChildAt(5) : inner.getChildAt(2);
            assertEquals(size, "点击开始连接", ((TextView) action).getText().toString());
            assertTrue(size + " connection button " + i, action.getHeight() >= dp(48));
            assertTrue(size, action.getBottom() <= card.getHeight());
            View button = card.getChildAt(1);
            assertEquals(size, card.getWidth(), button.getWidth());
            assertEquals(size, card.getHeight(), button.getHeight());
            if (i > 0) {
                View first = cards.getChildAt(0);
                assertTrue(size, first.getBottom() <= card.getTop() || first.getRight() <= card.getLeft());
            }
            assertTrue(size, cards.getTop() + card.getBottom() <= body.getHeight());
        }
        if (w >= dp(600) && h >= dp(280) && context.getResources().getConfiguration().fontScale <= 1f)
            assertTrue(size+" cards bottom="+(body.getTop() + cards.getBottom()),
                    body.getTop() + cards.getBottom() <= h);
    }

    @Test @Config(sdk = {28, 34}) public void shortLandscapeKeepsBothActionsOnScreen() {
        // A high-density head unit can have fewer than 600 dp left for the
        // picker. A full-card listener alone does not make the choice visible.
        for (int dpi : new int[]{160, 320}) {
            for (float scale : new float[]{1f, 1.5f, 2f}) {
                build(dpi, scale);
                Button[] buttons = new Button[2];
                TextView[] actions = new TextView[2];
                for (int i = 0; i < 2; i++) {
                    FrameLayout card = (FrameLayout) cards.getChildAt(i);
                    buttons[i] = (Button) card.getChildAt(1);
                    actions[i] = (TextView) ((LinearLayout) card.getChildAt(0)).getChildAt(5);
                }
                for (int[] panel : new int[][]{
                        {512, 252}, {1024, 192}, {480, 240}, {800, 320},
                        {360, 600}, {540, 292}, {1024, 600}}) {
                    int w = dp(panel[0]), h = dp(panel[1]);
                    size = w + "x" + h + " dpi=" + dpi + " scale=" + scale;
                    verify(w, h);
                    for (int i = 0; i < 2; i++) {
                        FrameLayout card = (FrameLayout) cards.getChildAt(i);
                        LinearLayout inner = (LinearLayout) card.getChildAt(0);
                        assertSame(size, buttons[i], card.getChildAt(1));
                        assertSame(size, inner, actions[i].getParent());
                        if (panel[0] >= 480) {
                            int bottom = body.getTop() + cards.getTop() + card.getTop()
                                    + inner.getTop() + actions[i].getBottom();
                            assertTrue(size + " action " + i + " bottom=" + bottom, bottom <= h);
                        }
                        if (panel[1] >= 600) assertSame(size, actions[i], inner.getChildAt(5));
                        assertTrue(size, buttons[i].performClick());
                    }
                }
            }
        }
        assertEquals(42, checked);
        assertEquals(84, clicks);
        System.out.println("Short landscape and restore: " + checked + " layouts, " + clicks + " clicks");
    }

    @Test public void widePickerUsesMoreSpaceAndStaysCentered() {
        for (int dpi : new int[]{160, 240, 320}) {
            build(dpi, 1f);
            // Window width, height and expected margin on each side, in dp.
            for (int[] panel : new int[][]{
                    {1024, 600, 24}, {1600, 540, 120}, {1920, 720, 192},
                    {2560, 720, 320}, {1920, 1080, 440}, {1024, 600, 24}}) {
                int w = dp(panel[0]), h = dp(panel[1]), side = dp(panel[2]);
                size = w + "x" + h + " dpi=" + dpi;
                verify(w, h);
                assertEquals(size, side, body.getLeft());
                assertEquals(size, side, w - body.getRight());
                assertEquals(size, w - 2 * side, cards.getWidth());
                assertEquals(size, dp(20), cards.getChildAt(1).getLeft() - cards.getChildAt(0).getRight());
            }
        }
    }

    @Test public void panelsAndRapidResize() {
        runMatrix(48, new float[]{1.0f, 1.3f, 1.6f});
    }

    @Test @Config(sdk = 34) public void largerInsetsAndFonts() {
        runMatrix(72, new float[]{1.0f, 1.5f, 2.0f});
    }

    private void runMatrix(int reserved, float[] scales) {
        for (int dpi : new int[]{160, 240, 320}) {
            for (float scale : scales) {
                build(dpi, scale);
                View button = ((ViewGroup) cards.getChildAt(0)).getChildAt(1);
                for (int[] panel : screens) {
                    int width = panel[0], height = panel[1] - dp(reserved);
                    if (width < dp(280) || height < dp(180)) continue;
                    size = width + "x" + height + " dpi=" + dpi + " scale=" + scale;
                    verify(width, height);
                }
                size = "window " + dpi + " " + scale;
                disconnect.setVisibility(View.VISIBLE);
                verify(dp(540), dp(320));
                verify(dp(1024), dp(384));
                assertTrue(size + " disconnect button", disconnect.getHeight() >= dp(48));
                assertSame(button, ((ViewGroup) cards.getChildAt(0)).getChildAt(1));
                button.performClick();
            }
        }
        assertEquals(3 * scales.length, clicks);
        System.out.println("Launcher widget measurements: " + checked);
    }
}
