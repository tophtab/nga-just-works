package gov.anzong.androidnga.activity.compose.drawer

import android.content.SharedPreferences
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
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == MIUIX_BOTTOM_BAR_STYLE_KEY) mutableConfig.value = MiuixHomeNavigationConfig(readStyle())
    }
    init { preferences.registerOnSharedPreferenceChangeListener(listener) }

    @JvmStatic
    fun initialStyle(): String = readStyle()
}
