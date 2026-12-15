import android.app.AlertDialog;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import java.lang.reflect.*;
import java.io.FileOutputStream;

/** Check the installed button styling in a test-only dialog. No phone or service required. */
public class Switch122Probe {
    static void offscreen(View v) {
        // API 24 scroll indicators require WindowManager AttachInfo, absent on an off-screen canvas.
        v.setScrollIndicators(0);
        if(v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g=(android.view.ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++) offscreen(g.getChildAt(i));
        }
    }
    static void check(Context app,String file,int width,float scale,boolean dark) throws Exception {
        Class.forName("n8").getField("a").set(null,dark?"dark":"light");
        Configuration config=new Configuration(app.getResources().getConfiguration());
        config.fontScale=scale;
        Context themed=app.createConfigurationContext(config);
        int theme=dark?android.R.style.Theme_Material_Dialog_Alert:android.R.style.Theme_Material_Light_Dialog_Alert;
        AlertDialog d=new AlertDialog.Builder(themed,theme)
                .setTitle("切换到安卓手机？")
                .setMessage("CarPlay 正在后台保持。切换会先断开 CarPlay，再启动 CarLife。")
                .setNegativeButton("取消",null).setPositiveButton("切换",null).create();
        d.create();
        Class<?> home=Class.forName("com.carmore.app.HomePhoneSwitch");
        Method style=home.getDeclaredMethod("styleActions",AlertDialog.class);
        style.setAccessible(true);
        Object owner=null;
        if(!Modifier.isStatic(style.getModifiers())) {
            Constructor<?> ctor=home.getDeclaredConstructor();
            ctor.setAccessible(true);
            owner=ctor.newInstance();
        }
        style.invoke(owner,d);
        View root=d.getWindow().getDecorView();
        root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(480,View.MeasureSpec.AT_MOST));
        root.layout(0,0,width,root.getMeasuredHeight());
        for(int id:new int[]{-1,-2}) {
            Button action=d.getButton(id);
            if(action.getHeight()<48 || action.getWidth()<48 || !action.isEnabled())
                throw new AssertionError("button "+action.getWidth()+"x"+action.getHeight());
            for(int i=0;i<action.getLineCount();i++) if(action.getLayout().getEllipsisCount(i)!=0)
                throw new AssertionError("cut button");
        }
        TextView msg=(TextView)root.findViewById(android.R.id.message);
        if(msg==null || msg.getLayout().getLineEnd(msg.getLineCount()-1)!=msg.length())
            throw new AssertionError("message");
        Bitmap image=Bitmap.createBitmap(width,root.getHeight(),Bitmap.Config.ARGB_8888);
        offscreen(root);
        root.draw(new Canvas(image));
        try(FileOutputStream stream=new FileOutputStream(file+".png")){
            image.compress(Bitmap.CompressFormat.PNG,100,stream);
        }
        System.out.println("PASS confirmation width="+width+" height="+root.getHeight()+" scale="+scale+" dark="+dark);
        image.recycle();
    }
    public static void main(String[] args) {
        try {
            if(Looper.getMainLooper()==null) Looper.prepareMainLooper();
            Class<?> at=Class.forName("android.app.ActivityThread");
            Object thread=at.getMethod("systemMain").invoke(null);
            Context system=(Context)at.getMethod("getSystemContext").invoke(thread);
            Context app=system.createPackageContext("com.unifiedconnect.app",0);
            check(app,args[0]+"/switch-light",480,1f,false);
            check(app,args[0]+"/switch-dark",350,1.3f,true);
            System.out.println("COMPLETE 2");
            System.exit(0);
        } catch(Throwable t) { t.printStackTrace(System.out); System.exit(1); }
    }
}
