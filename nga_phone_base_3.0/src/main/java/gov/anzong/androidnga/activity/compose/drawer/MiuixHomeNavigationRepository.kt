package gov.anzong.androidnga.activity.compose.drawer

import android.content.SharedPreferences
import androidx.annotation.Keep
import gov.anzong.androidnga.base.util.PreferenceUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One style preference. Classic ordering and retired visibility settings are never observed. */
internal object MiuixHomeNavigationRepository {
    private val preferences = PreferenceUtils.getDefaultPreferences()
    private fun readStyle(): String = MiuixHomeNavigationPolicy.resolveStyle(
        runCatching { preferences.getString(MIUIX_BOTTOM_BAR_STYLE_KEY, null) }.getOrNull(),
        runCatching { preferences.getString(MIUIX_HOME_NAV_KEY, null) }.getOrNull(),
    )
    private val mutableConfig = MutableStateFlow(MiuixHomeNavigationConfig(readStyle()))
    val config = mutableConfig.asStateFlow()

    // SharedPreferences holds listeners weakly. R8 must not discard this field after registration.
    @field:Keep
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == MIUIX_BOTTOM_BAR_STYLE_KEY || key == null) refreshStyle()
    }
    init { preferences.registerOnSharedPreferenceChangeListener(listener) }

    fun selectStyle(value: String) {
        PreferenceUtils.putData(MIUIX_BOTTOM_BAR_STYLE_KEY, MiuixHomeNavigationPolicy.style(value))
        // Publish to the mounted home even if preference notifications are delayed or absent.
        refreshStyle()
    }

    private fun refreshStyle() {
        mutableConfig.value = MiuixHomeNavigationConfig(readStyle())
    }

    fun initialStyle(): String = readStyle()
}
