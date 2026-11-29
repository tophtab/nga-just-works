package com.justwen.androidnga.ui.compose.miuix

import org.junit.Assert.*
import org.junit.Test

class HomeOverflowGeometryTest {
    private fun plan(single: List<Int>, paired: List<Int> = single, width: Int = 360,
                     height: Int = 552, singleWidth: Int = 240, pairedWidth: Int = 170) =
        homeOverflowGeometry(single, paired, singleWidth, pairedWidth, width, height, 8)

    @Test fun measuresAllSevenEightNineAndTenItemsNotJustEight() {
        for (count in 7..10) {
            val result = plan(List(count) { 48 })
            assertEquals(count * 48, result.height)
            assertEquals(count, result.splitIndex)
            assertEquals(1, result.columns)
            assertTrue(result.fits)
        }
    }

    @Test fun tallNinthAndTenthAreNotSilentlyClipped() {
        val rows = List(8) { 44 } + listOf(100, 120)
        val result = plan(rows, height = 700)
        assertEquals(572, result.height)
        assertTrue(result.fits)
    }

    @Test fun shortWideWindowUsesTwoContiguousTopToBottomColumns() {
        val result = plan(List(10) { 60 }, width = 1280, height = 380,
            singleWidth = 240, pairedWidth = 240)
        assertTrue(result.fits)
        assertEquals(2, result.columns)
        assertEquals(5, result.splitIndex)
        assertEquals(300, result.height)
        assertEquals((0..9).toList(), (0 until result.splitIndex).toList() +
            (result.splitIndex until 10).toList())
    }

    @Test fun doubleFontUsesWrappedIntrinsicHeightsAtCandidateWidth() {
        val result = plan(List(10) { 72 }, List(10) { 104 }, height = 540)
        assertEquals(520, result.height)
        assertEquals(2, result.columns)
        assertTrue(result.fits)
    }

    @Test fun unevenRowsChooseARealFittingSplitNotItemCountEstimate() {
        val rows = listOf(100, 100, 100, 40, 40, 40, 40, 40, 40)
        val result = plan(rows, height = 300)
        assertTrue(result.fits)
        assertEquals(3, result.splitIndex)
        assertEquals(300, result.height)
    }

    @Test fun impossiblePhysicalWindowReportsBoundaryWithoutPretendingToFit() {
        val result = plan(List(10) { 90 }, width = 200, height = 200)
        assertFalse(result.fits)
        assertEquals(900, result.height)
        assertEquals(10, result.splitIndex)
        assertEquals(1, result.columns)
    }

    @Test fun noTwoColumnsWhenTheirRealWidthDoesNotFit() {
        val result = plan(List(10) { 60 }, width = 300, height = 350)
        assertFalse(result.fits)
        assertEquals(600, result.height)
    }
}
