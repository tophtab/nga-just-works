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

}