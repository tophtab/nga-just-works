package android.view;
import java.util.ArrayList;
import java.util.List;
public final class ViewTreeObserver {
    public interface OnDrawListener { void onDraw(); }
    public interface OnPreDrawListener { boolean onPreDraw(); }
    private final List<OnDrawListener> draws = new ArrayList<>();
    private final List<OnPreDrawListener> preDraws = new ArrayList<>();
    private boolean alive = true;
    public void addOnDrawListener(OnDrawListener listener) { draws.add(listener); }
    public void removeOnDrawListener(OnDrawListener listener) { draws.remove(listener); }
    public void addOnPreDrawListener(OnPreDrawListener listener) { preDraws.add(listener); }
    public void removeOnPreDrawListener(OnPreDrawListener listener) { preDraws.remove(listener); }
    public boolean isAlive() { return alive; }
    public void dispatchOnDraw() { for (OnDrawListener listener : new ArrayList<>(draws)) listener.onDraw(); }
    public void dispatchOnPreDraw() { for (OnPreDrawListener listener : new ArrayList<>(preDraws)) listener.onPreDraw(); }
}