package com.justwen.androidnga.ui.compose.miuix

import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.core.content.edit
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.common.PreferenceKey.KEY_MIUIX_UI_SCALE

/** Percentages match the rc06 global scale control. Do not alter Android's system font scale. */
object MiuixUiScale {
    const val DEFAULT = 100
    val range = 80..110
    val values = range.map(Int::toString)
    val labels = values.map { "$it%" }

    fun read(prefs: SharedPreferences = ContextUtils.getDefaultSharedPreferences()): Int = try {
        prefs.getInt(KEY_MIUIX_UI_SCALE, DEFAULT).coerceIn(range)
    } catch (_: ClassCastException) {
        DEFAULT
    }

    fun save(percent: Int) = ContextUtils.getDefaultSharedPreferences().edit {
        putInt(KEY_MIUIX_UI_SCALE, percent.coerceIn(range))
    }
}

@Composable
internal fun rememberMiuixDensity(): Density {
    val platform = LocalDensity.current
    // A nested theme already inherits the outer density. Each independent ComposeView
    // (including a dialog host) observes the same preference for its own lifetime.
    if (isMiuixComposition) return platform
    val percent = rememberMiuixPreference(KEY_MIUIX_UI_SCALE, MiuixUiScale::read)
    return remember(platform, percent) {
        if (percent == MiuixUiScale.DEFAULT) platform
        else Density(platform.density * (percent / 100f), platform.fontScale)
    }
}
