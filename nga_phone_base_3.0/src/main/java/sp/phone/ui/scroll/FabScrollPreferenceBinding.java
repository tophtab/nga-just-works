package sp.phone.ui.scroll;

import android.content.SharedPreferences;
import gov.anzong.androidnga.base.util.ContextUtils;
import gov.anzong.androidnga.common.PreferenceKey;
import sp.phone.common.PhoneConfiguration;

/** Register once per view, not per pixel. Settings-off restores the eligible action immediately. */
public final class FabScrollPreferenceBinding implements SharedPreferences.OnSharedPreferenceChangeListener, AutoCloseable {
    private final SharedPreferences preferences;
    private FabScrollController controller;

    public FabScrollPreferenceBinding(FabScrollController controller) {
        this.controller = controller;
        preferences = ContextUtils.getSharedPreferences(PreferenceKey.PERFERENCE);
        preferences.registerOnSharedPreferenceChangeListener(this);
        controller.setEnabled(PhoneConfiguration.getInstance().isHidePostReplyOnScroll());
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences preferences, String key) {
        if (controller != null && (key == null || PreferenceKey.HIDE_POST_REPLY_ON_SCROLL.equals(key))) {
            // Read the source directly: listener registration order is not a state contract.
            controller.setEnabled(preferences.getBoolean(PreferenceKey.HIDE_POST_REPLY_ON_SCROLL, false));
        }
    }

    @Override public void close() {
        preferences.unregisterOnSharedPreferenceChangeListener(this);
        controller = null;
    }
}
