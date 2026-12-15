import android.media.AudioTrack;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** The installed player handles a short write while the fake sink simulates preemption. */
public final class Prompt122Probe {
    static final class Sink extends AudioTrack {
        int first, extra, rc;
        boolean lose;
        Field gate;
        Object manager;
        Sink() { super(3,44100,12,2,32768,1); }
        @Override public int getPlayState() { return PLAYSTATE_PLAYING; }
        @Override public int write(byte[] data,int offset,int count) {
            if (offset!=0 || count!=16 || ++first>1) throw new AssertionError("prefix");
            if (lose) try { gate.setBoolean(manager,false); }
            catch (Exception bad) { throw new AssertionError(bad); }
            return rc;
        }
        @Override public int write(byte[] data,int offset,int count,int how) {
            if (how!=WRITE_NON_BLOCKING || offset!=8 || count!=8 || ++extra>1)
                throw new AssertionError("tail");
            return 4; // A second short return must terminate.
        }
    }

    static void verify(Object owner) throws Exception {
        Class<?> cls=owner.getClass();
        boolean cd=cls.getName().equals("cd");
        Field track=cls.getField("b"), role=cls.getField(cd?"s":"A"), active=cls.getDeclaredField("cmPrompt");
        active.setAccessible(true);
        Method write=cls.getMethod("d",int.class,byte[].class);
        Method begin=active.getType().getMethod("begin",int.class,AudioTrack.class);
        Sink sink=new Sink();
        sink.manager=owner;
        sink.gate=cls.getField(cd?"q":"y");
        track.set(owner,sink);
        try {
            for(int i=0;i<8;i++) {
                int kind=i==3?1:0;
                role.setInt(owner,kind);
                sink.gate.setBoolean(owner,i!=2);
                sink.first=sink.extra=0;
                sink.lose=i==1;
                sink.rc=new int[]{8,8,8,8,0,-1,7,16}[i];
                active.set(owner,begin.invoke(null,kind,sink));
                write.invoke(owner,16,new byte[16]);
                if(sink.first!=(i==2?0:1) || sink.extra!=(i==0?1:0)) throw new AssertionError("case "+i);
            }
            System.out.println("PASS "+cls.getName()+" 8 prompt cases including focus loss, VR and short write");
        } finally {
            track.set(owner,null);
            active.set(owner,null);
            role.setInt(owner,0);
            sink.gate.setBoolean(owner,false);
            sink.release();
        }
    }
}
