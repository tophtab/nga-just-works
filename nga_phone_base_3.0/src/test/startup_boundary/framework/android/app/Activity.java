package android.app;
import android.R;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
public class Activity {
    private final Window window = new Window();
    private final ViewGroup content = new ViewGroup();
    public Window getWindow() { return window; }
    @SuppressWarnings("unchecked") public <T extends View> T findViewById(int id) { return id == R.id.content ? (T)content : null; }
    public boolean isFinishing() { return false; }
    public boolean hasWindowFocus() { return true; }
}