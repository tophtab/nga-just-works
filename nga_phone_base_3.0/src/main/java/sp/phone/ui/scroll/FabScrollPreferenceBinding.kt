package sp.phone.ui.scroll

import android.content.SharedPreferences
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.common.PreferenceKey
import sp.phone.common.PhoneConfiguration

/**
 * Register once per view, not per pixel. Settings-off restores the eligible action immediately.
 */
class FabScrollPreferenceBinding(target: Target) :
    SharedPreferences.OnSharedPreferenceChangeListener,
    AutoCloseable {

    fun interface Target {
        fun setEnabled(enabled: Boolean)
    }

    private val preferences: SharedPreferences =
        ContextUtils.getSharedPreferences(PreferenceKey.PERFERENCE)
    private var target: Target? = target

    init {
        preferences.registerOnSharedPreferenceChangeListener(this)
        target.setEnabled(PhoneConfiguration.getInstance().isHidePostReplyOnScroll())
    }

    override fun onSharedPreferenceChanged(preferences: SharedPreferences, key: String?) {
        val currentTarget = target ?: return
        if (key == null || PreferenceKey.HIDE_POST_REPLY_ON_SCROLL == key) {
            // Read the source directly: listener registration order is not a state contract.
            currentTarget.setEnabled(
                preferences.getBoolean(PreferenceKey.HIDE_POST_REPLY_ON_SCROLL, false),
            )
        }
    }

    override fun close() {
        preferences.unregisterOnSharedPreferenceChangeListener(this)
        target = null
    }
}
