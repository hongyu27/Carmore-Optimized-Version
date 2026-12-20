package android.widget;

public class TextView extends android.view.View {
    public String text = "";
    public boolean single = true;
    public int writes;
    public CharSequence getText() { checkThread(); return text; }
    public void setText(int id) { checkThread(); writes++; text = Integer.toHexString(id); }
    public void setText(CharSequence value) { checkThread(); writes++; text = value.toString(); }
    public void setSingleLine(boolean value) { checkThread(); single = value; }
    public void setGravity(int value) { checkThread(); }
    public void setEllipsize(Object value) { checkThread(); }
}
