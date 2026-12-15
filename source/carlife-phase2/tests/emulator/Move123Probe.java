import android.os.Looper;
import android.view.MotionEvent;
import java.io.*;
import java.lang.reflect.*;
import java.util.ArrayDeque;

/** app_process, APK on classpath. Actual 116 encoder/socket writer, in-memory transport only. */
public class Move123Probe {
    static Method send;
    static Object manager;
    static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }
    static void event(int down, int action, int x, int... ids) throws Exception {
        MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[ids.length];
        MotionEvent.PointerProperties[] props = new MotionEvent.PointerProperties[ids.length];
        for (int i = 0; i < ids.length; i++) {
            coords[i] = new MotionEvent.PointerCoords();
            coords[i].x = x + i * 10;
            coords[i].y = 180 + i * 10;
            props[i] = new MotionEvent.PointerProperties();
            props[i].id = ids[i];
        }
        MotionEvent e = MotionEvent.obtain(down, down+5, action, ids.length, props, coords,
                0, 0, 1f, 1f, 1, 0, 0x1002, 0);
        try { send.invoke(manager, e); } finally { e.recycle(); }
    }

    static void run() throws Exception {
        if (Looper.getMainLooper()==null) Looper.prepareMainLooper();
        Class<?> cls = Class.forName("qb2"), socket = Class.forName("wk2"),
                ctx = Class.forName("v00"), msg = Class.forName("nv"), item = Class.forName("pb2"),
                proto = Class.forName("com.baidu.carlife.protobuf.CarlifeTouchActionProto$CarlifeTouchAction");
        manager = cls.getMethod("c").invoke(null);
        send = cls.getMethod("f", MotionEvent.class);
        int[] dims = {1280,720,1280,720,0,0,1280,720};
        for(int i=0;i<dims.length;i++) cls.getField(((char)('E'+i))+"0").setInt(manager,dims[i]);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Object link = socket.getConstructor(String.class,java.net.Socket.class).newInstance("Touch",null);
        socket.getField("e").set(link,new BufferedOutputStream(out));
        ctx.getField("k").set(ctx.getMethod("a").invoke(null),link);
        cls.getField("cmSocket").set(manager,link);
        ArrayDeque<?> queue = (ArrayDeque<?>)cls.getField("d").get(manager);
        Object lock = cls.getField("c").get(manager);
        Method add = cls.getMethod("a",msg,int.class);
        synchronized (lock) {
            Object opaque = msg.getConstructor(boolean.class).newInstance(true);
            cls.getMethod("cmSend",socket,msg).invoke(manager,link,opaque);
            check(out.size()==8,"warmup");
            out.reset();
            add.invoke(manager,opaque,2);
            for (int i=0; i<40; i++) add.invoke(manager,opaque,0x102);
            event(1,2,20,0);
            check(queue.size()==41,"critical only saturation");
            for (Object pending:queue)
                check(item.getField("a").get(pending)==opaque,"no opaque eviction");
            for (int i=41;i<64;i++) add.invoke(manager,opaque,2);
            event(50,0,60,0);
            check(queue.size()==64,"backpressure on a new gesture only");
            queue.clear();
            event(50,2,65,0);
            event(50,261,65,0,1);
            event(50,262,65,0,1);
            event(50,1,69,0);
            check(queue.isEmpty(),"no unpaired moves/up after capacity recovers");
            event(51,0,60,0);
            event(51,1,70,0);
            check(queue.size()==2,"fresh down after capacity recovers");
            queue.clear();
            for (int i=0;i<50;i++) event(i+1,2,i+10,0);
            check(queue.size()==32,"bounded MOVE work");
            event(51,3,40,0);
            check(queue.size()==32 && item.getField("b").getInt(queue.getLast())==3,
                    "cancel priority under pressure");
            queue.clear();
            event(1,0,40,0);
            for(int i=0;i<1000;i++) event(1,2,i,0);
            event(1,261,70,0,1);
            event(1,2,80,0,1);
            event(1,2,90,0,1);
            event(1,2,91,1,0);
            event(1,262,100,1,0);
            event(1,2,110,1);
            event(1,1,120,1);
            event(2,0,130,1);
            event(2,2,140,1);
            event(2,3,150,1);
            check(queue.size()==11,"down/drag/pinch/reorder/up/cancel boundaries: "+queue.size());
        }
        int[] actions={0,2,261,2,2,262,2,1,0,2,3};
        int[] xs={40,999,70,90,91,100,110,120,130,140,150};
        for (int n=0;n<300;n++) {
            synchronized (lock) { if(queue.isEmpty() && !cls.getField("Z").getBoolean(manager)) break; }
            Thread.sleep(10);
        }
        Thread.sleep(30);
        DataInputStream bytes = new DataInputStream(new ByteArrayInputStream(out.toByteArray()));
        for (int i=0;i<actions.length;i++) {
            byte[] body=new byte[bytes.readUnsignedShort()];
            bytes.readUnsignedShort();
            check(bytes.readInt()==0x68001,"command id");
            bytes.readFully(body);
            Object p = proto.getMethod("parseFrom",byte[].class).invoke(null,(Object)body);
            boolean two=i>=2 && i<=5;
            int[] expect={actions[i],xs[i],180,two?xs[i]+10:0,two?190:0};
            int k=0;
            for(String name:new String[]{"Action","X","Y","Pointerx","Pointery"})
                check((Integer)proto.getMethod("get"+name).invoke(p)==expect[k++],name+" packet "+i);
        }
        check(bytes.available()==0,"no repeated frames");
        System.out.println("PASS D5 writer: 11 frames, exact coordinates, 1000 moves, critical/opaque retention"+
                Class.forName("com.carmore.carlife.Move123").getMethod("summary").invoke(null));
        cls.getMethod("l").invoke(manager);
        System.out.println("COMPLETE 11 exact D5 wire packets");
    }

    public static void main(String[] args) {
        try { run(); System.exit(0); }
        catch(Throwable t) { t.printStackTrace(); System.exit(1); }
    }
}
