package gov.anzong.androidnga.base.util;

import android.content.Context;
import android.content.pm.PackageManager;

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
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED;
    }

    public static void request(FragmentActivity activity, @Nullable Callback callback, String permission) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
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
        if (fragment == null || !fragment.isAdded()) {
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

    public static void requestAsync(Fragment fragment, @Nullable Callback callback, String permission) {
        request(fragment, callback, permission);
    }

    private static void dispatch(FragmentManager fm, String permission, @Nullable Callback callback) {
        if (fm.isStateSaved()) {
            deliver(callback, false);
            return;
        }
        PermissionHostFragment host = (PermissionHostFragment) fm.findFragmentByTag(HOST_TAG);
        if (host == null) {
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
        private static final int REQUEST_CODE = 0x4E47;
        @Nullable
        private Callback mPendingCallback;

        @SuppressWarnings("deprecation")
        void requestPermission(String permission, @Nullable Callback callback) {
            mPendingCallback = callback;
            requestPermissions(new String[]{permission}, REQUEST_CODE);
        }

        @SuppressWarnings("deprecation")
        @Override
        public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
            super.onRequestPermissionsResult(requestCode, permissions, grantResults);
            if (requestCode != REQUEST_CODE) {
                return;
            }
            Callback callback = mPendingCallback;
            mPendingCallback = null;
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            deliver(callback, granted);
        }
    }
}
