package sp.phone.ui.scroll;

import android.annotation.SuppressLint;
import android.view.View;
import com.google.android.material.floatingactionbutton.FloatingActionButton;

/** Transient presentation must never overwrite Material's permission/user visibility. */
public final class FabScrollVisibility {
    private FabScrollVisibility() { }

    /**
     * Narrow Material compatibility boundary: transient scrolling must distinguish
     * the app's permission/availability visibility from its temporary scroll state.
     * Public getVisibility/isShown cannot preserve that distinction after a hide.
     */
    @SuppressLint("RestrictedApi")
    public static boolean isActionAvailable(FloatingActionButton fab) {
        return fab != null && fab.getUserSetVisibility() == View.VISIBLE;
    }

    @SuppressLint("RestrictedApi")
    public static void render(FloatingActionButton fab, boolean visible) {
        if (fab == null || fab.getUserSetVisibility() != View.VISIBLE) return;
        // Material 1.12 hide/show(listener, fromUser) is package-private. Its public internal
        // visibility setter preserves userSetVisibility and does not leave a hide animation.
        fab.internalSetVisibility(visible ? View.VISIBLE : View.INVISIBLE, false);
    }
}
