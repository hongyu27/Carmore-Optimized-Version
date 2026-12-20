package android.view;

import java.util.HashMap;
import java.util.Map;

/** Host-side stand-in for the existing frag_main controls. */
public class View {
    public static final int VISIBLE = 0, INVISIBLE = 4, GONE = 8;
    private final Thread owner = Thread.currentThread();
    public final Map<Integer, View> children = new HashMap<>();
    public boolean pressed;
    public interface OnClickListener { void onClick(View view); }
    public OnClickListener listener;
    public boolean clickable;
    public void setOnClickListener(OnClickListener l) { checkThread(); listener = l; clickable = l != null; }
    public void setClickable(boolean value) { checkThread(); clickable = value; }
    public int visibility, cancelled;
    public void checkThread() {
        if (owner != Thread.currentThread()) throw new AssertionError("worker touched a view");
    }
    @SuppressWarnings("unchecked")
    public <T extends View> T findViewById(int id) {
        checkThread();
        return (T) children.get(id);
    }
    public void setVisibility(int value) { checkThread(); visibility = value; }
    public void cancelPendingInputEvents() { checkThread(); cancelled++; }
    public void setPressed(boolean value) { checkThread(); pressed = value; }
}
