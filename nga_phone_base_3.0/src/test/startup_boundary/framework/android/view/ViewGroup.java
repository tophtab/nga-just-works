package android.view;
public class ViewGroup extends View {
    private int childCount;
    public int getChildCount() { return childCount; }
    public void setChildCount(int value) { childCount = value; }
}