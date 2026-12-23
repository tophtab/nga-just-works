package com.justwen.androidnga.base.service.api

interface IThemeManagerService {

    companion object {
        const val ROUTER_PATH = "/service/theme"
    }

    fun isNightMode(): Boolean

    fun getThemeIndex(): Int

    fun getTheme(): Int

    /** 当前外观是否为 Miuix（HyperOS）风格。 */
    fun isMiuixStyle(): Boolean

    /** 当前外观是否为 Material 3 Expressive 风格。 */
    fun isExpressiveStyle(): Boolean = false

    /** Material 3 Expressive 下是否启用系统动态取色（Material You）。 */
    fun isExpressiveDynamicColor(): Boolean = false

    /** Material 3 Expressive 专属配色方案标识。 */
    fun getExpressiveColorScheme(): String = "violet"

}