package gov.anzong.androidnga.base.util;

import android.content.Context;
import android.content.pm.PackageManager;
import android.util.SparseArray;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;

/**
 * Runtime permission helper using a headless AndroidX Fragment (replaces legacy RxPermissions).
 */
public class PermissionUtils {

    private static final String HOST_TAG = "nga_permission_request_host";

    public interface Callback {
        void onResult(boolean granted);
    }

    private PermissionUtils() {
    }

    public static boolean hasPermission(Context context, String permission) {
        return context != null && permission != null
                && ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED;
    }

    public static void request(FragmentActivity activity, @Nullable Callback callback, String permission) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed() || permission == null) {
            deliver(callback, false);
            return;
        }
        if (hasPermission(activity, permission)) {
            deliver(callback, true);
            return;
        }
        dispatch(activity.getSupportFragmentManager(), permission, callback);
    }

    public static void request(Fragment fragment, @Nullable Callback callback, String permission) {
        if (fragment == null || !fragment.isAdded() || permission == null) {
            deliver(callback, false);
            return;
        }
        Context context = fragment.getContext();
        if (context == null) {
            deliver(callback, false);
            return;
        }
        if (hasPermission(context, permission)) {
            deliver(callback, true);
            return;
        }
        dispatch(fragment.getChildFragmentManager(), permission, callback);
    }

    private static void dispatch(FragmentManager fm, String permission, @Nullable Callback callback) {
        if (fm.isDestroyed() || fm.isStateSaved()) {
            deliver(callback, false);
            return;
        }
        Fragment existing = fm.findFragmentByTag(HOST_TAG);
        PermissionHostFragment host;
        if (existing instanceof PermissionHostFragment) {
            host = (PermissionHostFragment) existing;
        } else {
            host = new PermissionHostFragment();
            fm.beginTransaction().add(host, HOST_TAG).commitNow();
        }
        host.requestPermission(permission, callback);
    }

    private static void deliver(@Nullable Callback callback, boolean granted) {
        if (callback != null) {
            callback.onResult(granted);
        }
    }

    public static class PermissionHostFragment extends Fragment {
        private static final int REQUEST_CODE_BASE = 0x4E00;
        private static final int REQUEST_CODE_SPAN = 0x0100;

        private final SparseArray<Callback> mPendingCallbacks = new SparseArray<>();
        private int mNextOffset;

        @SuppressWarnings("deprecation")
        void requestPermission(String permission, @Nullable Callback callback) {
            int requestCode = REQUEST_CODE_BASE + (mNextOffset++ % REQUEST_CODE_SPAN);
            Callback previous = mPendingCallbacks.get(requestCode);
            if (previous != null) {
                mPendingCallbacks.remove(requestCode);
                deliver(previous, false);
            }
            if (callback != null) {
                mPendingCallbacks.put(requestCode, callback);
            }
            requestPermissions(new String[]{permission}, requestCode);
        }

        @SuppressWarnings("deprecation")
        @Override
        public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
            super.onRequestPermissionsResult(requestCode, permissions, grantResults);
            Callback callback = mPendingCallbacks.get(requestCode);
            if (callback == null) {
                return;
            }
            mPendingCallbacks.remove(requestCode);
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            deliver(callback, granted);
        }

        @Override
        public void onDestroy() {
            mPendingCallbacks.clear();
            super.onDestroy();
        }
    }
}
