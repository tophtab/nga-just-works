package com.justwen.androidnga.ui.compose.miuix

import android.app.Activity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Window-level chrome that legacy hosts publish to their Miuix pages: the Activity title (which
 * fragments keep setting through `Activity.setTitle`) and an options-menu generation that bumps
 * whenever the host invalidates its options menu.
 */
class MiuixChromeState {

    var title: String by mutableStateOf("")
        private set

    var menuGeneration: Int by mutableIntStateOf(0)
        private set

    fun updateTitle(title: CharSequence?) {
        this.title = title?.toString().orEmpty()
    }

    fun invalidateMenu() {
        menuGeneration++
    }
}

/** Implemented by Activities whose pages may render with Miuix or Material 3 Expressive. */
interface MiuixChromeOwner {
    val miuixChrome: MiuixChromeState

    /** Appearance captured when the Activity was created; stable for the Activity's lifetime. */
    val isMiuixStyle: Boolean

    /** Material 3 Expressive appearance captured when the Activity was created. */
    val isExpressiveStyle: Boolean
        get() = false
}

/** Whether [activity] renders its pages with Miuix; falls back to the global setting. */
fun isMiuixHost(activity: Activity?): Boolean =
    (activity as? MiuixChromeOwner)?.isMiuixStyle ?: NgaUiStyle.isMiuix()

/** Whether [activity] renders its pages with Material 3 Expressive; falls back to the global setting. */
fun isExpressiveHost(activity: Activity?): Boolean =
    (activity as? MiuixChromeOwner)?.isExpressiveStyle ?: NgaUiStyle.isExpressive()

/**
 * Recreates this Activity if the global appearance no longer matches the one it was created with.
 * Returns `true` when [Activity.recreate] was triggered.
 */
fun <T> T.recreateIfAppearanceChanged(): Boolean where T : Activity, T : MiuixChromeOwner {
    if (shouldRecreateForAppearanceChange(
            isFinishing = isFinishing,
            appearanceExitInProgress = NgaUiStyle.appearanceExitInProgress,
            activityIsMiuix = isMiuixStyle,
            activityIsExpressive = isExpressiveStyle,
            currentIsMiuix = NgaUiStyle.isMiuix(),
            currentIsExpressive = NgaUiStyle.isExpressive(),
        )
    ) {
        recreate()
        return true
    }
    return false
}

internal fun shouldRecreateForAppearanceChange(
    isFinishing: Boolean,
    appearanceExitInProgress: Boolean,
    activityIsMiuix: Boolean,
    activityIsExpressive: Boolean,
    currentIsMiuix: Boolean,
    currentIsExpressive: Boolean,
): Boolean = !isFinishing &&
    !appearanceExitInProgress &&
    (activityIsMiuix != currentIsMiuix || activityIsExpressive != currentIsExpressive)

/**
 * Marker for fragments that draw a complete Miuix page, including its top app bar, while the
 * Miuix appearance is active. Hosts use it to skip their legacy toolbar and inset handling.
 */
interface MiuixFragment
