package gov.anzong.androidnga.activity.compose.drawer

import android.content.SharedPreferences
import androidx.annotation.Keep
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey.KEY_MIUIX_PROFILE_STYLE
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Independent bottom bar and profile preferences. Classic ordering and retired visibility settings are never observed. */
internal object MiuixHomeNavigationRepository {
    private val preferences = PreferenceUtils.getDefaultPreferences()
    private fun readStyle(): String = MiuixHomeNavigationPolicy.resolveStyle(
        runCatching { preferences.getString(MIUIX_BOTTOM_BAR_STYLE_KEY, null) }.getOrNull(),
        runCatching { preferences.getString(MIUIX_HOME_NAV_KEY, null) }.getOrNull(),
    )
    fun profileStyle(): MiuixProfileStyle = MiuixProfileStyle.from(
        runCatching { preferences.getString(KEY_MIUIX_PROFILE_STYLE, null) }.getOrNull(),
    )
    private fun readConfig() = MiuixHomeNavigationConfig(readStyle(), profileStyle())
    private val mutableConfig = MutableStateFlow(readConfig())
    val config = mutableConfig.asStateFlow()

    // SharedPreferences holds listeners weakly. R8 must not discard this field after registration.
    @field:Keep
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == MIUIX_BOTTOM_BAR_STYLE_KEY || key == KEY_MIUIX_PROFILE_STYLE || key == null) refreshStyle()
    }
    init { preferences.registerOnSharedPreferenceChangeListener(listener) }

    fun selectStyle(value: String) {
        PreferenceUtils.putData(MIUIX_BOTTOM_BAR_STYLE_KEY, MiuixHomeNavigationPolicy.style(value))
        // Publish to the mounted home even if preference notifications are delayed or absent.
        refreshStyle()
    }

    fun selectProfileStyle(value: String) {
        PreferenceUtils.putData(KEY_MIUIX_PROFILE_STYLE, MiuixProfileStyle.from(value).value)
        refreshStyle()
    }

    private fun refreshStyle() {
        mutableConfig.value = readConfig()
    }

    fun initialStyle(): String = readStyle()
}
