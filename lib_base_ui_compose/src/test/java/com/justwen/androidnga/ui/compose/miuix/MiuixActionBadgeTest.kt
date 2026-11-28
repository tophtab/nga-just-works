package com.justwen.androidnga.ui.compose.miuix

import org.junit.Assert.*
import org.junit.Test

class MiuixActionBadgeTest {
    @Test fun labelIsHiddenForNonpositiveCountsAndCappedAfter99() {
        for (count in listOf(Int.MIN_VALUE, -1, 0)) assertNull(miuixActionBadgeLabel(count))
        for (count in listOf(1, 8, 10, 99)) assertEquals(count.toString(), miuixActionBadgeLabel(count))
        for (count in listOf(100, 101, Int.MAX_VALUE)) assertEquals("99+", miuixActionBadgeLabel(count))
    }

    @Test fun accessibilityKeepsTheRealCountRatherThanTheTruncatedLabel() {
        assertEquals("最近被喷", miuixActionBadgeDescription("最近被喷", 0))
        assertEquals("最近被喷", miuixActionBadgeDescription("最近被喷", -1))
        assertEquals("最近被喷，8条未读", miuixActionBadgeDescription("最近被喷", 8))
        assertEquals("最近被喷，100条未读", miuixActionBadgeDescription("最近被喷", 100))
        assertEquals("最近被喷，2147483647条未读", miuixActionBadgeDescription("最近被喷", Int.MAX_VALUE))
    }
}
