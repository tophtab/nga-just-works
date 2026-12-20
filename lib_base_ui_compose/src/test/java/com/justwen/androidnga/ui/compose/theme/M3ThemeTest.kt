package com.justwen.androidnga.ui.compose.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class M3ThemeTest {

    @Test
    fun colorSchemeMatchesClassicNgaThemesAndReadableDarkPrimary() {
        assertEquals(PrimaryBrown, ngaM3ColorScheme(darkTheme = false, themeIndex = 0).primary)
        assertEquals(PrimaryGreen, ngaM3ColorScheme(darkTheme = false, themeIndex = 1).primary)
        assertEquals(PrimaryBlack, ngaM3ColorScheme(darkTheme = false, themeIndex = 2).primary)
        assertEquals(Color(0xFFFFF8E7), ngaM3ColorScheme(darkTheme = false, themeIndex = 0).background)

        val dark = ngaM3ColorScheme(darkTheme = true, themeIndex = 0)
        assertEquals(PrimaryGreen, dark.primary)
        assertEquals(Color(0xFF080C10), dark.background)
    }

    @Test
    fun resolveDarkThemePrefersThemeManagerOverSystemDark() {
        assertFalse(resolveM3DarkTheme(systemDark = true, serviceNightMode = false))
        assertTrue(resolveM3DarkTheme(systemDark = false, serviceNightMode = true))
        assertTrue(resolveM3DarkTheme(systemDark = true, serviceNightMode = null))
        assertFalse(resolveM3DarkTheme(systemDark = false, serviceNightMode = null))
    }
}
