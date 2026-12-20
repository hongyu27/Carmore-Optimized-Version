package android.widget;

public class ImageView extends android.view.View {
    public int image, writes, uiMode;
    private Object drawable;
    public ImageView getResources() { checkThread(); return this; }
    public ImageView getConfiguration() { checkThread(); return this; }
    public Object getDrawable() { checkThread(); return drawable; }
    public void setImageResource(int value) {
        checkThread();
        image = value;
        drawable = new Object();
        writes++;
    }
}
