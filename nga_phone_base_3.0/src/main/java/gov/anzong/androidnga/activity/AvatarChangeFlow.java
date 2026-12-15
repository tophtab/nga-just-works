package gov.anzong.androidnga.activity;

import android.os.Looper;
import android.widget.Toast;
import androidx.fragment.app.FragmentActivity;
import gov.anzong.androidnga.R;

/** Direct system-picker route. No Avatar URL-entry Activity, storage permission or saved URI. */
public final class AvatarChangeFlow {
    private static final String TAG = "avatar_change_picker";
    private AvatarChangeFlow() { }

    public static void start(FragmentActivity activity, Runnable onSuccess) {
        start(activity, onSuccess, null);
    }

    // The retired Activity shim needs a completion callback for cancellation/failure as well.
    static void start(FragmentActivity activity, Runnable onSuccess, Runnable onFinished) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) { finish(onFinished); return; }
        if (Looper.myLooper() != Looper.getMainLooper()) {
            activity.runOnUiThread(() -> start(activity, onSuccess, onFinished));
            return;
        }
        if (activity.getSupportFragmentManager().isStateSaved()) { finish(onFinished); return; }
        if (activity.getSupportFragmentManager().findFragmentByTag(TAG) != null) return;
        AvatarChangePickerFragment fragment = AvatarChangePickerFragment.newInstance(onSuccess, onFinished);
        // Synchronous attachment prevents two rapid entry clicks from launching duplicate pickers.
        try {
            activity.getSupportFragmentManager().beginTransaction().add(fragment, TAG).commitNow();
        } catch (IllegalStateException ignored) {
            Toast.makeText(activity, R.string.avatar_change_picker_unavailable, Toast.LENGTH_SHORT).show();
            finish(onFinished);
        }
    }

    private static void finish(Runnable callback) { if (callback != null) callback.run(); }
}
