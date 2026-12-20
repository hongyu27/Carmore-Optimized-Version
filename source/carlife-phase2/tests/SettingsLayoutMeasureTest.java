package com.carmore.carlife;

import android.content.Context;
import android.content.res.AssetManager;
import android.content.res.Configuration;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import static org.junit.Assert.*;

/** Read the original APK's actual layouts. Recreate the dynamic SaveMenu, USB and key bindings. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28)
public class SettingsLayoutMeasureTest {
    private String scenario;

    private static void measure(View root, int w, int h) {
        int width = View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY);
        int height = View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY);
        root.measure(width, height);
        root.layout(0,0,w,h);
    }

    private void readable(TextView t) {
        String name = scenario+" "+t.getText();
        assertTrue(name+" empty", t.getWidth() > 0 && t.getHeight() > 0);
        assertNotNull(name, t.getLayout());
        assertTrue(name+" cut", t.getLayout().getHeight() <= t.getHeight());
        for (int i=0; i<t.getLineCount(); i++) assertEquals(name, 0, t.getLayout().getEllipsisCount(i));
    }

    private static LinearLayout saveMenu(Context c, ViewGroup nav) {
        LinearLayout save = new LinearLayout(c);
        save.setId(0x7f0a01c3);
        save.addView(new ImageView(c),AudioOptions.dp(save,21),AudioOptions.dp(save,21));
        TextView t = new TextView(c);
        t.setText("保存日志");
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setTextSize(18);
        save.addView(t,new LinearLayout.LayoutParams(0,-2,1));
        nav.addView(save,-1,AudioOptions.dp(save,52));
        return save;
    }

    private void separate(ViewGroup row) {
        assertTrue(scenario+" action overlaps",row.getChildAt(0).getRight() <= row.getChildAt(1).getLeft());
        assertTrue(scenario+" no caption",row.getChildAt(0).getWidth() > 0);
    }

    @Test public void menu() throws Exception {
        int cases = 0;
        Context app = RuntimeEnvironment.getApplication();
        for (int dpi : new int[]{160,240,320}) for (float font : new float[]{1f,1.3f})
                for (int night : new int[]{Configuration.UI_MODE_NIGHT_NO,Configuration.UI_MODE_NIGHT_YES}) {
            Configuration config = new Configuration(app.getResources().getConfiguration());
            config.densityDpi = dpi;
            config.fontScale = font;
            config.uiMode = (config.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | night;
            Context c = app.createConfigurationContext(config);
            AssetManager.class.getMethod("addAssetPath",String.class).invoke(c.getAssets(),System.getenv("A"));
            LayoutInflater inflater = LayoutInflater.from(c).cloneInContext(c);
            inflater.setFactory((name, ctx, attrs) -> !name.endsWith("SquareCardView") ? null :
                    new FrameLayout(ctx,attrs) {
                        @Override protected void onMeasure(int w, int h) { super.onMeasure(w,w); }
                    });
            ViewGroup root = (ViewGroup)inflater.inflate(0x7f0d0044,null);
            root.findViewById(0x7f0a021d).setVisibility(View.GONE);
            ScrollView detail = root.findViewById(0x7f0a01d4);
            detail.setVisibility(View.VISIBLE);
            View[] nav = new View[8], pages = new View[8];
            nav[7] = root.findViewById(0x7f0a01bd);
            pages[7] = root.findViewById(0x7f0a00c1);
            pages[0] = root.findViewById(0x7f0a00c2);
            LinearLayout save = saveMenu(c,(ViewGroup)nav[7].getParent());
            int[] saves = {0};
            save.setOnClickListener(v -> saves[0]++);
            assertNotNull(SettingsMenu.merge(root,nav,pages));
            int[] ids = {0x7f0a00c2,0x7f0a00c8,0x7f0a00c4,0x7f0a00c5,0x7f0a00c6};
            // The original w0() puts the selected page in one padded card.
            for (int id : ids) {
                LinearLayout pane = root.findViewById(id);
                pane.setVisibility(View.VISIBLE);
                int edge = AudioOptions.dp(root,16);
                pane.setPadding(edge,0,edge,0);
            }
            TextView desc = root.findViewById(0x7f0a0097);
            desc.setText("从系统设置返回后继续查看当前已选择的默认连接方式");
            TextView bt = root.findViewById(0x7f0a0076);
            bt.setText("A long Bluetooth phone name used for a wrapping test");
            TextView status = root.findViewById(0x7f0a0217);
            status.setText("显示状态栏和导航栏");
            ((TextView)root.findViewById(0x7f0a0254)).setText("画面与显示");
            ((TextView)root.findViewById(0x7f0a006d)).setText("主题 · 跟随系统");
            ConnectLayout.title(root);
            SettingsLayout.bind(root);
            LinearLayout list = root.findViewById(0x7f0a025a);
            ViewGroup usb = (ViewGroup)inflater.inflate(0x7f0d004c,list,false);
            SettingsLayout.deviceRow(usb);
            ((TextView)usb.findViewById(0x7f0a025e)).setText("带有很长设备名称的 USB 存储器");
            ((TextView)usb.findViewById(0x7f0a025c)).setText("取消忽略");
            list.addView(usb);
            LinearLayout grants = root.findViewById(0x7f0a01db);
            ViewGroup permission = (ViewGroup)inflater.inflate(0x7f0d004b,grants,false);
            SettingsLayout.deviceRow(permission);
            ((TextView)permission.findViewById(0x7f0a01d8)).setText("读取存储空间权限");
            ((TextView)permission.findViewById(0x7f0a01da)).setText("已授权");
            grants.addView(permission);
            LinearLayout grid = root.findViewById(0x7f0a014f);
            LinearLayout line = new LinearLayout(c);
            line.setWeightSum(4);
            for (int i=0; i<4; i++) line.addView(inflater.inflate(0x7f0d0049,line,false));
            View key = line.getChildAt(0);
            TextView title = key.findViewById(0x7f0a0173);
            TextView info = key.findViewById(0x7f0a0174);
            title.setText("下一首歌曲");
            info.setText("方向盘多功能按键");
            grid.addView(line,-1,-2);
            SettingsLayout.keys(grid);
            int target = AudioOptions.dp(root,48);
            for (int[] size : new int[][]{{800,480},{1024,384},{1280,360},{1280,480},
                    {1920,720},{2560,720},{1080,960},{1280,640},{1920,800},{2560,1080},{3440,1440},{800,480}}) {
                scenario = size[0]+"×"+size[1]+" "+dpi+"dpi ×"+font+" "+night;
                measure(root,size[0],size[1]);
                assertTrue(scenario+" scroll viewport",detail.getHeight() >= target);
                assertTrue(scenario+" log tap",save.getHeight() >= target);
                readable((TextView)save.getChildAt(1));
                readable(desc);
                readable(status);
                readable(bt);
                readable(root.findViewById(0x7f0a0153));
                readable(title);
                readable(info);
                for (int id : new int[]{0x7f0a0075,0x7f0a0150,0x7f0a014a,0x7f0a0151,0x7f0a0262}) {
                    TextView button = root.findViewById(id);
                    readable(button);
                    assertTrue(scenario+" tap "+button.getText(),
                            button.getWidth() >= target && button.getHeight() >= target);
                }
                separate((ViewGroup)root.findViewById(0x7f0a0262).getParent());
                separate(usb);
                separate(permission);
                assertSame(key,((ViewGroup)grid.getChildAt(0)).getChildAt(0));
                assertTrue(scenario+" small key "+key.getWidth(),key.getWidth() >= target*2);
                assertSame(save,root.findViewById(0x7f0a01c3));
                save.performClick();
                cases++;
            }
            assertEquals(12,saves[0]);
        }
        System.out.println("Measured CarLife settings layouts: "+cases);
    }
}
