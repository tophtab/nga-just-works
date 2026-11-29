package sp.phone.ui.scroll;

import android.content.SharedPreferences;
import gov.anzong.androidnga.base.util.ContextUtils;
import gov.anzong.androidnga.common.PreferenceKey;
import sp.phone.common.PhoneConfiguration;

/**
 * Register once per view, not per pixel. Settings-off restores the eligible action immediately.
 * The target is narrow because a classic FAB is owned by its Coordinator behavior, while a Miuix
 * FAB is owned by {@link FabScrollController}.
 */
public final class FabScrollPreferenceBinding implements SharedPreferences.OnSharedPreferenceChangeListener, AutoCloseable {

    public interface Target {
        void setEnabled(boolean enabled);
    }

    private final SharedPreferences preferences;
    private Target target;

    public FabScrollPreferenceBinding(Target target) {
        this.target = target;
        preferences = ContextUtils.getSharedPreferences(PreferenceKey.PERFERENCE);
        preferences.registerOnSharedPreferenceChangeListener(this);
        target.setEnabled(PhoneConfiguration.getInstance().isHidePostReplyOnScroll());
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences preferences, String key) {
        if (target != null && (key == null || PreferenceKey.HIDE_POST_REPLY_ON_SCROLL.equals(key))) {
            // Read the source directly: listener registration order is not a state contract.
            target.setEnabled(preferences.getBoolean(PreferenceKey.HIDE_POST_REPLY_ON_SCROLL, false));
        }
    }

    @Override public void close() {
        preferences.unregisterOnSharedPreferenceChangeListener(this);
        target = null;
    }
}
