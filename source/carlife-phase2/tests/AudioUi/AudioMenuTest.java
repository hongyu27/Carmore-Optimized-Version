package com.carmore.carlife;

import android.content.Context;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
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
public class AudioMenuTest {
    Context context;
    LinearLayout card, row;
    TextView value, help;
    int clicks;

    @Before public void createAudioPage() {
        context = RuntimeEnvironment.getApplication();
        card = new LinearLayout(context);
        card.setTag("carplay_card");
        card.setOrientation(LinearLayout.VERTICAL);
        row = new LinearLayout(context);
        row.setOnClickListener(v -> clicks++);
        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(context);
        title.setText("麦克风");
        labels.addView(title);
        help = new TextView(context);
        help.setSingleLine(true);
        help.setEllipsize(TextUtils.TruncateAt.END);
        help.setText("选择车机或手机麦克风（均为增强版）");
        labels.addView(help);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        value = new TextView(context);
        value.setId(0x7f0a01b6);
        value.setSingleLine(true);
        value.setEllipsize(TextUtils.TruncateAt.END);
        value.setMaxWidth(130);
        value.setText("车机麦克风(标准)");
        row.addView(value, new LinearLayout.LayoutParams(-2, -2));
        row.addView(new TextView(context), 16, 40);
        card.addView(row, -1, -2);
    }

    private void render(int mode, int selected) {
        RouteStatus status = new RouteStatus(mode, selected, 3, 3, new RouteStatus.Port(true, 3),
            new RouteStatus.Port(false, 12), new RouteStatus.Track(3, 1), new RouteStatus.Track(3, 12));
        RoutePanel.show(card, value, status, () -> clicks++);
    }

    private void measure(int width) {
        card.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        card.layout(0, 0, width, card.getMeasuredHeight());
    }

    private static String text(View v) {
        if (v instanceof TextView) return ((TextView)v).getText().toString();
        if (!(v instanceof ViewGroup)) return "";
        ViewGroup group = (ViewGroup)v;
        StringBuilder out = new StringBuilder();
        for (int i=0; i<group.getChildCount(); i++) out.append(text(group.getChildAt(i))).append(" ");
        return out.toString();
    }

    @Test public void statusHasItsOwnBoxAndDoesNotAccumulate() {
        render(-1, 2);
        render(-1, 2);
        measure(495);
        assertEquals(2, card.getChildCount());
        View first = card.getChildAt(0);
        assertNotNull("status needs a framed background", first.getBackground());
        assertTrue(first.getHeight() >= 72);
        assertTrue(text(first).contains("音轨状态"));
        assertTrue(text(first).contains("未连接"));
        assertTrue(text(first).contains("双轨"));
        assertTrue("manual refresh must be an actual control", hasAction(first));
        assertFalse(text(first).contains("导航播报"));
    }

    private static boolean hasAction(View v) {
        if (v.isClickable() && v.getMinimumHeight() >= 48) return true;
        if (v instanceof ViewGroup) {
            ViewGroup parent = (ViewGroup) v;
            for (int i=0; i<parent.getChildCount(); i++)
                if (hasAction(parent.getChildAt(i))) return true;
        }
        return false;
    }

    @Test public void narrowRowsCanGrowWithoutReplacingOriginalControl() {
        render(-1, 2);
        measure(305);
        assertNull(value.getEllipsize());
        assertNull(help.getEllipsize());
        assertTrue(value.getMaxLines() > 1);
        assertTrue(help.getMaxLines() > 1);
        assertTrue(value.getMaxWidth() <= 150);
        assertTrue(row.performClick());
        assertEquals(1, clicks);
        assertSame(row, value.getParent());
        measure(495);
        assertTrue(value.getMaxWidth() > 130);
    }

    @Test public void microphoneDescriptionDoesNotContradictStandardMode() {
        render(-1, 2);
        assertTrue(value.getText().toString().contains("标准"));
        assertFalse(help.getText().toString().contains("均为增强版"));
        assertTrue(help.getText().toString().contains("手机麦克风"));
    }

    @Test public void refreshAndReconnectKeepRelevantInformation() {
        render(1, 2);
        String single = text(card.getChildAt(0));
        assertTrue(single.contains("单轨"));
        assertTrue(single.contains("重连"));
        assertTrue(single.contains("刷新"));
        assertTrue(hasAction(card.getChildAt(0)));
        render(2, 2);
        String both = text(card.getChildAt(0));
        assertTrue(both.contains("音乐"));
        assertTrue(both.contains("导航播报"));
        assertFalse(both.contains("单轨"));
        render(0, 1);
        assertFalse(text(card.getChildAt(0)).contains("导航播报"));
        assertTrue(text(card.getChildAt(0)).contains("未确认"));
    }
}
