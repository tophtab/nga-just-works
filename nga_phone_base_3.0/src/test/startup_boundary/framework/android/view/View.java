package android.view;
public class View {
    private final ViewTreeObserver observer = new ViewTreeObserver();

    private boolean shown = true;
    private boolean windowFocus = true;
    public ViewTreeObserver getViewTreeObserver() { return observer; }
    public void post(Runnable runnable) { fixture.Environment.queue.add(runnable); }
    public boolean isShown() { return shown; }
    public void setShown(boolean value) { shown = value; }
    public boolean hasWindowFocus() { return windowFocus; }
    public void setWindowFocus(boolean value) { windowFocus = value; }
}