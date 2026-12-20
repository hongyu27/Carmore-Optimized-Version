// Run only in check.sh's isolated app_process and fresh temporary directory.
import android.content.*;
import android.os.Looper;
import java.io.*;
import java.lang.reflect.*;
import java.util.concurrent.*;

public final class Log119Probe {
    private static int checks;
    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        System.out.println("PASS " + what);
        checks++;
    }

    private static void verify(final File root) throws Exception {
        if (Looper.getMainLooper()==null) Looper.prepareMainLooper();
        Context ctx = new ContextWrapper(null) {
            @Override public File getFilesDir() { return root; }
            @Override public Context getApplicationContext() { return this; }
            @Override public Intent registerReceiver(BroadcastReceiver r, IntentFilter i) {return null;}
        };
        Class<?> diag = Class.forName("CarMoreDiagnostics");
        Class.forName("v00").getField("p").setInt(null,2);
        diag.getMethod("start", Context.class).invoke(null,ctx);
        diag.getMethod("connected").invoke(null);
        Method sample=diag.getDeclaredMethod("cmSample");
        sample.setAccessible(true);
        sample.invoke(null);
        sample.invoke(null);
        diag.getMethod("disconnected").invoke(null);
        Thread.sleep(5100);
        sample.invoke(null);
        Class<?> bridge = Class.forName("CarMoreAoaTransport");
        bridge.getMethod("event", String.class).invoke(bridge.getConstructor().newInstance(),
                "usb123 synthetic transfer check");
        bridge.getMethod("reportPresence", android.hardware.usb.UsbManager.class,
                android.hardware.usb.UsbDevice.class).invoke(null,null,null);
        Field io=diag.getDeclaredField("io");
        io.setAccessible(true);
        ((ExecutorService)io.get(null)).submit(new Runnable(){public void run(){}}).get(20,TimeUnit.SECONDS);
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        Method snapshot=diag.getDeclaredMethod("writeSnapshot", Context.class, OutputStream.class);
        snapshot.setAccessible(true);
        snapshot.invoke(null,ctx,out);
        String result=out.toString("UTF-8");
        boolean v13=result.startsWith("CarMore V1.3 (124) Android connection log");
        check(v13 || result.startsWith("CarMore V1.2 R9 (123) Android connection log"), "supported header");
        check(result.contains("elapsedRealtimeMs"), "monotonic clock label");
        check(result.contains("engine started version="+(v13 ? 124 : 123)+" sdk=24"), "run version");
        check(result.contains("local channels ready mode=2"), "local readiness");
        check(result.contains("health123 session=1 phase=live mode=2") && result.contains("touchPeak=0"),
                "live sample with touch counts");
        check(result.contains("health123 session=1 phase=idle mode=2") && result.split("health123 session=").length==3,
                "one post-disconnect sample without duplicate");
        check(result.contains("usb123 synthetic transfer check"), "USB event exported");
        check(result.contains("usb123 after release state=unknown"), "unknown permission recorded safely");
        check(!result.contains(root.getPath()), "test path absent");
    }

    public static void main(String[] args) {
        int code=1;
        File parent = new File(args[0]);
        File logs = new File(parent, "android-connection-log");
        if (!parent.getPath().startsWith("/data/local/tmp/carmore-") || logs.exists())
            throw new AssertionError("fresh emulator directory required");
        try {
            verify(parent);
            System.out.println("COMPLETE "+checks+" diagnostics");
            code=0;
        } catch(Throwable t) {
            t.printStackTrace();
        } finally {
            new File(logs,"current.log").delete();
            logs.delete();
        }
        System.exit(code);
    }
}
