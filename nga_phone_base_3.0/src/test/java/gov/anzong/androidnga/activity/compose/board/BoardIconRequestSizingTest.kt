package gov.anzong.androidnga.activity.compose.board

import androidx.compose.ui.unit.Density
import org.junit.Assert.assertEquals
import org.junit.Test

class BoardIconRequestSizingTest {
    @Test
    fun requestUsesTheRenderedIconPixelsAcrossDensityAndTileStyles() {
        listOf(
            Triple(Density(1f), false, 48),
            Triple(Density(2f), false, 96),
            Triple(Density(3f), false, 144),
            Triple(Density(1f), true, 40),
            Triple(Density(1.5f), true, 60),
            Triple(Density(3f), true, 120),
        ).forEach { (density, expressive, expectedPx) ->
            assertEquals(expectedPx, boardIconRequestSizePx(density, expressive))
        }
    }
}