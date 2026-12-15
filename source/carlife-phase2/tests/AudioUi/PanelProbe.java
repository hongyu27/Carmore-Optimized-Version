package com.carmore.carlife;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.FileOutputStream;

/** Isolated API 24 emulator test. Load the views and theme resources from the installed APK. */
public final class PanelProbe {
    private static int refreshes;

    private static void checkLayout(View v) {
        if (v.getVisibility() != View.VISIBLE) return;
        if (v instanceof TextView) {
            TextView t = (TextView) v;
            String text=t.getText().toString();
            int state=text.indexOf("当前双轨");
            if (state>=0 && t.getLayout().getLineForOffset(state)!=t.getLayout().getLineForOffset(state+3)) {
                throw new AssertionError("split dual-track label");
            }
            for (int i=0;i<t.getLineCount();i++) {
                if (t.getLayout().getEllipsisCount(i) != 0) throw new AssertionError("truncated text");
                if (t.getLayout().getLineWidth(i) > t.getWidth()+1) throw new AssertionError("overflow");
            }
            if ("刷新".contentEquals(t.getText())) {
                if (v.getHeight() < 48 || !v.performClick()) throw new AssertionError("refresh disabled");
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup)v;
            for (int i=0;i<group.getChildCount();i++) checkLayout(group.getChildAt(i));
        }
    }

    private static void render(Context base, String path, int width, boolean night, float scale, int mode,
                               int chosen, boolean missing, int requested) throws Exception {
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.uiMode = (config.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
                | (night ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO);
        config.fontScale = scale;
        Context c = base.createConfigurationContext(config);
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setTag("carplay_card");
        root.setPadding(16,12,16,6);
        root.setBackgroundColor(c.getResources().getColor(0x7f060031));
        RouteStatus status = new RouteStatus(mode,chosen,3,requested,
                new RouteStatus.Port(true,3), new RouteStatus.Port(false,12),
                new RouteStatus.Track(3,1), missing ? null : new RouteStatus.Track(3,12));
        for (int n=0;n<2;n++) RoutePanel.show(root, new TextView(c), status, () -> refreshes++);
        root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        root.layout(0,0,width,root.getMeasuredHeight());
        if (root.getChildCount()!=1 || root.getHeight()<72) throw new AssertionError("bad card count or height");
        checkLayout(root);
        Bitmap bitmap = Bitmap.createBitmap(width,root.getHeight(),Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(bitmap));
        try(FileOutputStream out=new FileOutputStream(path+".png")) {
            bitmap.compress(Bitmap.CompressFormat.PNG,100,out);
        }
        System.out.println("OK "+path+" "+width+"x"+root.getHeight());
        bitmap.recycle();
    }

    public static void main(String[] args) {
        try {
            if (Looper.getMainLooper()==null) Looper.prepareMainLooper();
            Class<?> at=Class.forName("android.app.ActivityThread");
            Object thread=at.getMethod("systemMain").invoke(null);
            Context system=(Context)at.getMethod("getSystemContext").invoke(thread);
            Context app=system.createPackageContext("com.unifiedconnect.app",0);
            render(app,args[0]+"/offline",527,false,1,-1,2,true,3);
            render(app,args[0]+"/dual",527,false,1,2,2,false,3);
            render(app,args[0]+"/single",527,true,1,1,2,false,3);
            render(app,args[0]+"/narrow",340,true,1.3f,2,1,true,4);
            if(refreshes!=4) throw new AssertionError("refresh count "+refreshes);
            System.out.println("COMPLETE 4");
            System.exit(0);
        } catch(Throwable e) { e.printStackTrace(); System.exit(1); }
    }
}
