import android.view.MotionEvent;
import android.view.View;
import android.os.Looper;
import java.lang.reflect.Method;
import java.lang.reflect.Field;
import java.util.Arrays;

public class CmProbe {
    static int checks;
    static void check(boolean pass, String label) {
        if (!pass) throw new AssertionError(label);
        checks++;
        System.out.println("PASS "+label);
    }
    static void verify(String name,String method) throws Exception {
        Class<?> c = Class.forName(name,false,CmProbe.class.getClassLoader());
        for (Method m: c.getDeclaredMethods()) if(m.getName().equals(method)) {
            check(true,"method resolved "+m);
            return;
        }
        throw new NoSuchMethodException(name+"."+method);
    }
    static MotionEvent motion(int action,int x,int y) {
        return MotionEvent.obtain(1L,2L,action,x,y,0);
    }
    // The installed DEX owns the gesture state and the actual writer. Both
    // test channels are in-memory only and never open a socket.
    static void disconnect(Object receiver, Object listener, Method touch, Object guard, Field active)
            throws Exception {
        Class<?> cls=receiver.getClass(), wire=Class.forName("wk2"), msg=Class.forName("nv");
        Class<?> connection=Class.forName("v00"), oldGesture=Class.forName("sr0");
        Object host=connection.getMethod("a").invoke(null);
        Object first=wire.getConstructor(String.class,java.net.Socket.class).newInstance("Touch",null);
        Object second=wire.getConstructor(String.class,java.net.Socket.class).newInstance("Touch",null);
        java.io.ByteArrayOutputStream data=new java.io.ByteArrayOutputStream();
        wire.getField("e").set(second,new java.io.BufferedOutputStream(data));
        Field current=connection.getField("k"), owner=cls.getField("cmSocket");
        Method send=cls.getMethod("cmSend",wire,msg);
        Object command=msg.getConstructor(boolean.class).newInstance(true);
        current.set(host,first);
        MotionEvent down=motion(0,450,310);
        try { touch.invoke(listener,null,down); } finally { down.recycle(); }
        if (active.getInt(guard)!=1 || owner.get(receiver)!=first) throw new AssertionError("down");
        java.util.ArrayDeque queue=(java.util.ArrayDeque)cls.getField("d").get(receiver);
        queue.addLast(Class.forName("pb2").getConstructor(msg,int.class).newInstance(command,2));
        Object legacy=oldGesture.getConstructor().newInstance();
        cls.getField("cmLegacy").set(receiver,legacy);
        java.util.Timer previous=new java.util.Timer(true), newer=new java.util.Timer(true);
        Field timer=oldGesture.getField("c"), pending=oldGesture.getField("d");
        try {
            timer.set(legacy,previous);
            Class<?> task=Class.forName("rr0");
            java.util.TimerTask late=(java.util.TimerTask)task.getConstructor(oldGesture,float.class,float.class)
                    .newInstance(legacy,80f,140f);
            pending.set(legacy,late);
            cls.getMethod("l").invoke(receiver);
            if (active.getInt(guard)!=0 || !queue.isEmpty() || owner.get(receiver)!=null ||
                    timer.get(legacy)!=null || pending.get(legacy)!=null)
                throw new AssertionError("gesture cleanup");
            current.set(host,second);
            for (int action:new int[]{2,1,0}) {
                MotionEvent e=motion(action,451,300);
                try { touch.invoke(listener,null,e); } finally { e.recycle(); }
                if (active.getInt(guard)!=(action==0?1:0)) throw new AssertionError("late motion");
            }
            timer.set(legacy,newer);
            late.run();
            if (timer.get(legacy)!=newer || (Integer)send.invoke(receiver,first,command)!=0 || data.size()!=0)
                throw new AssertionError("late timer or detached writer");
            if ((Integer)send.invoke(receiver,second,command)!=8 || data.size()!=8)
                throw new AssertionError("current writer");
            System.out.println("PASS D6 old motion, queue, timer, writer and fresh down");
        } finally {
            previous.cancel();
            newer.cancel();
            current.set(host,null);
            cls.getMethod("l").invoke(receiver);
        }
    }
    static void probe(boolean patched) throws Exception {
        // The original transport creates a main-thread Handler even for an in-memory stream.
        if(Looper.getMainLooper()==null) Looper.prepareMainLooper();
        verify("zc","onAudioFocusChange");
        verify("dd","onAudioFocusChange");
        verify("b70","l");
        verify("b70","o");
        verify("com.baidu.carlifevehicle.CarlifeActivity","onCreate");
        verify("mb2","onTouch");
        Class<?> cls=Class.forName("qb2");
        Object receiver=cls.getMethod("c").invoke(null);
        Method pixel=cls.getMethod("e",float.class,boolean.class);
        int[] dims={1280,800,1280,720,0,40,1280,720};
        for(int i=0;i<dims.length;i++){
            Field f=cls.getDeclaredField(((char)('E'+i))+"0");
            f.setAccessible(true);
            f.setInt(receiver,dims[i]);
        }
        float[] xs={0,640,1279.5f,1280,1400};
        float[] ys={40,400,759.5f,760,900};
        int[] expectedX={0,640,1279,patched?1279:1280,patched?1279:1280};
        int[] expectedY={0,360,719,patched?719:720,patched?719:720};
        for(int i=0;i<xs.length;i++){
            int x=(Integer)pixel.invoke(receiver,xs[i],true);
            int y=(Integer)pixel.invoke(receiver,ys[i],false);
            System.out.println("qb2.e "+xs[i]+","+ys[i]+" -> "+x+","+y);
            check(x==expectedX[i] && y==expectedY[i],"pixel "+i);
        }
        if (patched) {
            Field gf=cls.getDeclaredField("cmGuard");
            gf.setAccessible(true);
            Object guard=gf.get(receiver);
            Field af=guard.getClass().getDeclaredField("active");
            af.setAccessible(true);
            Object listener=Class.forName("mb2").getConstructor().newInstance();
            Method touch=listener.getClass().getMethod("onTouch",View.class,MotionEvent.class);
            int[] actions={0,2,1,0,2,1};
            int[] vertical={20,460,460,50,900,900};
            int[] expected={0,0,0,1,1,0};
            for(int i=0;i<actions.length;i++){
                MotionEvent e=motion(actions[i],200,vertical[i]);
                try {
                    boolean consumed=(Boolean)touch.invoke(listener,null,e);
                    check(consumed && af.getInt(guard)==expected[i],"mb2.onTouch "+i);
                } finally { e.recycle(); }
            }
            disconnect(receiver,listener,touch,guard,af);
        }
    }
    public static void main(String[] args) {
        try {
            probe(args.length>0 && "patched".equals(args[0]));
            System.out.println("COMPLETE "+checks);
            System.exit(0);
        } catch(Throwable t){t.printStackTrace();System.exit(1);}
    }
}
