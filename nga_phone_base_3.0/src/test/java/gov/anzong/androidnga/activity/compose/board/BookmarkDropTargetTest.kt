package gov.anzong.androidnga.activity.compose.board

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BookmarkDropTargetTest {
    private class Tile(val index: Int, y: Int) {
        val offset = IntOffset(0, y)
        val size = IntSize(100, 50)
    }

    private fun target(tiles: List<Tile>, headers: Int, count: Int, x: Float, y: Float) =
        tiles.firstOrNull { bookmarkDropHit(it.index - headers, count, it.offset, it.size, x, y) }

    @Test fun classicAndBothMiuixHeaderCountsExcludeHeadingsAndBottomInset() {
        for (headers in 0..2) {
            val visible = List(headers + 3) { Tile(it, it * 50) }
            for (index in visible.indices) {
                val target = target(visible, headers, 2, 40f, index * 50f + 10f)
                assertEquals(index.takeIf { it in headers until headers + 2 }, target?.index)
            }
            assertNull(target(visible, headers, 2, -1f, headers * 50f + 10f))
            assertNull(target(visible, headers, 0, 40f, headers * 50f + 10f))
        }
    }

    @Test fun edgeScrollCanBringANewRowUnderTheSamePointerInALongList() {
        val before = List(6) { Tile(990 + it, it * 50) }
        val after = List(6) { Tile(991 + it, it * 50) }
        assertEquals(995, target(before, 2, 1000, 1f, 280f)?.index)
        assertEquals(996, target(after, 2, 1000, 1f, 280f)?.index)
    }
}
