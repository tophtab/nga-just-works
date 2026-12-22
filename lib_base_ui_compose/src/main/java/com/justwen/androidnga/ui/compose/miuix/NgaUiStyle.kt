package com.justwen.androidnga.ui.compose.miuix

import com.justwen.androidnga.base.router.ServiceRegistry
import com.justwen.androidnga.base.service.api.IThemeManagerService

/**
 * Appearance switch shared by every module. The application owns the stored value through
 * [IThemeManagerService]; screens read the rendered value once per Activity. A stored
 * appearance change keeps the old UI stable through a normal animated task exit and
 * applies the new value for the next launch.
 */
object NgaUiStyle {
    @get:JvmStatic
    @set:JvmStatic
    var appearanceExitInProgress: Boolean = false

    private fun service(): IThemeManagerService? = ServiceRegistry.getOrNull()

    /** Whether pages render with Miuix (HyperOS) components instead of the classic UI. */
    fun isMiuix(): Boolean = service()?.isMiuixStyle() == true

    /** Whether pages render with the Material 3 Expressive design system. */
    fun isExpressive(): Boolean = service()?.isExpressiveStyle() == true

    /** Whether Material 3 Expressive follows system wallpaper colors (Material You). */
    fun isExpressiveDynamicColor(): Boolean = service()?.isExpressiveDynamicColor() != false

    fun isNightMode(): Boolean = service()?.isNightMode() == true
}
