package com.justwen.androidnga.ui.compose.theme

import androidx.compose.foundation.Indication
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class M3ThemeTest {

    @Test
    fun colorSchemeMatchesClassicNgaThemeIndices() {
        assertEquals(PrimaryBrown, ngaM3ColorScheme(darkTheme = false, themeIndex = 0).primary)
        assertEquals(PrimaryGreen, ngaM3ColorScheme(darkTheme = false, themeIndex = 1).primary)
        assertEquals(PrimaryBlack, ngaM3ColorScheme(darkTheme = false, themeIndex = 2).primary)
        assertEquals(Color(0xFFFFF8E7), ngaM3ColorScheme(darkTheme = false, themeIndex = 0).background)

        val dark = ngaM3ColorScheme(darkTheme = true, themeIndex = 0)
        assertEquals(PrimaryNight, dark.primary)
        assertEquals(Color(0xFF080C10), dark.background)
    }

    @Test
    fun material3ThemeProvidesIndicationNodeFactory() {
        var indication: Indication? = null
        val scope = CoroutineScope(Dispatchers.Unconfined + BroadcastFrameClock())
        val recomposer = Recomposer(scope.coroutineContext)
        val composition = Composition(UnitApplier(), recomposer)
        try {
            composition.setContent {
                MaterialTheme(colorScheme = ngaM3ColorScheme(darkTheme = false, themeIndex = 0)) {
                    indication = LocalIndication.current
                }
            }
        } finally {
            composition.dispose()
            recomposer.cancel()
            scope.cancel()
        }
        assertTrue(
            "Material3 MaterialTheme must provide an IndicationNodeFactory, got $indication",
            indication is IndicationNodeFactory,
        )
    }

    private class UnitApplier : AbstractApplier<Unit>(Unit) {
        override fun insertTopDown(index: Int, instance: Unit) = Unit
        override fun insertBottomUp(index: Int, instance: Unit) = Unit
        override fun remove(index: Int, count: Int) = Unit
        override fun move(from: Int, to: Int, count: Int) = Unit
        override fun onClear() = Unit
    }
}
