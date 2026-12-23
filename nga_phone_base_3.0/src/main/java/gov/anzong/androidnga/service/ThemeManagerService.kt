package gov.anzong.androidnga.service

import com.justwen.androidnga.base.service.api.IThemeManagerService
import sp.phone.theme.ThemeManager

class ThemeManagerService : IThemeManagerService {
    override fun isNightMode(): Boolean {
        return ThemeManager.getInstance().isNightMode()
    }

    override fun getThemeIndex(): Int {
        return ThemeManager.getInstance().getThemeIndex()
    }

    override fun getTheme(): Int {
        return ThemeManager.getInstance().getTheme(true)
    }

    override fun isMiuixStyle(): Boolean {
        return ThemeManager.getInstance().isMiuixStyle()
    }

    override fun isExpressiveStyle(): Boolean {
        return ThemeManager.getInstance().isExpressiveStyle()
    }

    override fun isExpressiveDynamicColor(): Boolean {
        return ThemeManager.getInstance().isExpressiveDynamicColor()
    }

    override fun getExpressiveColorScheme(): String {
        return ThemeManager.getInstance().getExpressiveColorScheme()
    }
}