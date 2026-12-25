package com.justwen.androidnga.ui.compose.miuix

import org.junit.Assert.assertEquals
import org.junit.Test
import top.yukonga.miuix.kmp.theme.defaultTextStyles

class MainSettingsTitleTextStylesTest {
    @Test
    fun onlyMainAndCollapsedSettingsTitlesIncreaseByTwoSp() {
        val base = defaultTextStyles()
        val actual = mainSettingsTitleTextStyles(base)

        assertEquals(base.title1.fontSize.value + 2f, actual.title1.fontSize.value)
        assertEquals(base.title3.fontSize.value + 2f, actual.title3.fontSize.value)
        assertEquals(base.title2, actual.title2)
        assertEquals(base.title4, actual.title4)
        assertEquals(base.body1, actual.body1)
    }
}
