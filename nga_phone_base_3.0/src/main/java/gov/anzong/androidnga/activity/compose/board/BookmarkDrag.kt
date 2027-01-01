package gov.anzong.androidnga.activity.compose.board

import androidx.compose.animation.core.animate
import androidx.compose.foundation.lazy.grid.LazyGridItemInfo
import androidx.compose.foundation.lazy.grid.LazyGridLayoutInfo
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.anim.folmeSpring

internal fun bookmarkDropHit(
    index: Int,
    count: Int,
    offset: IntOffset,
    size: IntSize,
    x: Float,
    y: Float,
): Boolean = index in 0 until count &&
    x >= offset.x && x <= offset.x + size.width &&
    y >= offset.y && y <= offset.y + size.height

private fun bookmarkDropTarget(
    visible: List<LazyGridItemInfo>,
    gridItemOffset: Int,
    bookmarkCount: Int,
    x: Float,
    y: Float,
): LazyGridItemInfo? = visible.firstOrNull {
    bookmarkDropHit(it.index - gridItemOffset, bookmarkCount, it.offset, it.size, x, y)
}

internal val BookmarkPlacement = folmeSpring<IntOffset>(damping = 0.9f, response = 0.30f)

/** A heading appends (null); card slots run from zero through the end of the section. */
internal data class BookmarkDrop(val groupId: String, val slot: Int?)

internal fun Modifier.bookmarkDropOverlay(
    grid: LazyGridState, sections: List<BookmarkSection>, color: Color, drag: () -> BookmarkDrag?,
): Modifier = pointerInput(grid) {
    // The long-press detector delivers MOVE deltas but no coordinates in onDragEnd. Observe UP
    // before the tile commits, in the stationary grid's coordinates, without taking the gesture.
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type != PointerEventType.Release) continue
            val up = event.changes.singleOrNull() ?: continue
            drag()?.aimAtRelease(grid.layoutInfo, up.position)
        }
    }
}.drawWithContent {
    // Draw above the lifted card, which obscures the destination's background.
    drawContent()
    val drop = drag()?.destination ?: return@drawWithContent
    val slot = drop.slot ?: return@drawWithContent
    val section = sections.firstOrNull { it.group.id == drop.groupId } ?: return@drawWithContent
    val afterLast = slot == section.boards.size
    val anchor = section.firstTile + slot.coerceAtMost(section.boards.lastIndex)
    val layout = grid.layoutInfo
    val tile = layout.visibleItemsInfo.firstOrNull { it.index == anchor } ?: return@drawWithContent
    val right = if (layoutDirection == LayoutDirection.Rtl) !afterLast else afterLast
    val inset = 2.dp.toPx()
    val x = tile.offset.x + if (right) tile.size.width - inset else inset
    val top = tile.offset.y - layout.viewportStartOffset
    val gap = 8.dp.toPx()
    drawLine(color, Offset(x, top + gap), Offset(x, top + tile.size.height - gap), 3.dp.toPx(), StrokeCap.Round)
}

/** In-group moves are live. A different section is highlighted, but only changed on release. */
internal class BookmarkDrag(
    val key: String,
    private var index: Int,
    private val firstTile: Int,
    private val groupId: String,
    private val model: ForumBoardViewModel,
    private val sections: List<BookmarkSection>,
    private val grab: Offset,
    private val rtl: Boolean,
) {
    private val snapshot = model.beginBookmarkReorder()
    private var candidate = model.bookmarkBoardsLiveData.value
    // Membership is fixed for this gesture. Do not filter the entire collection for each MOVE.
    private val groups = model.bookmarkGroups.value
    private val count = groups.visible(candidate, groupId).let { members ->
        if (members.getOrNull(index)?.let(::bookmarkStableKey) == key) members.size else 0
    }
    var destination by mutableStateOf<BookmarkDrop?>(null)
        private set
    private var pointer: Offset? = null
    private var edgeSpeed = 0f

    // MOVE events stop while a finger is held still. Keep discovering groups beyond the viewport.
    suspend fun followEdge(grid: LazyGridState, edge: Float) {
        if (sections.size == 1) return
        var last = withFrameNanos { it }
        while (!released) {
            val now = withFrameNanos { it }
            if (edgeSpeed != 0f) {
                val seconds = (now - last).coerceAtMost(32_000_000L) / 1_000_000_000f
                move(Offset.Zero, grid, edge, edgeSpeed * seconds)
            }
            last = now
        }
    }

    private var displacement = Offset.Zero
    var offset by mutableStateOf(Offset.Zero)
        private set
    var lift by mutableFloatStateOf(0f)
        private set
    var released by mutableStateOf(false)
        private set

    fun move(delta: Offset, grid: LazyGridState, edge: Float, frameScroll: Float = 0f) {
        if (released || count == 0 || candidate !== model.bookmarkBoardsLiveData.value ||
            groups != model.bookmarkGroups.value
        ) return
        offset += delta
        displacement += delta
        val layout = grid.layoutInfo
        // Several moves may arrive before the next layout. Track the logical slot, not the old key.
        val tile = layout.visibleItemsInfo.firstOrNull { it.index == firstTile + index }
        if (sections.size > 1) {
            val at = pointer ?: tile?.let { Offset(it.offset.x + grab.x, it.offset.y + grab.y) } ?: return
            pointer = at + delta
        }
        val origin = tile?.offset
        val beforeScroll = offset
        val x = pointer?.x ?: (origin ?: return).x + tile.size.width / 2f + offset.x
        val y = pointer?.y ?: (origin ?: return).y + tile.size.height / 2f + offset.y
        val overshoot = when {
            y < layout.viewportStartOffset + edge -> (y - layout.viewportStartOffset - edge).coerceAtLeast(-edge)
            y > layout.viewportEndOffset - edge -> (y - layout.viewportEndOffset + edge).coerceAtMost(edge)
            else -> 0f
        }
        // Keep the existing single-group gesture; multi-section scrolling is frame-rate independent.
        edgeSpeed = overshoot * 17f
        val scroll = if (sections.size > 1) frameScroll else overshoot
        if (scroll != 0f) {
            val consumed = Offset(0f, grid.dispatchRawDelta(scroll))
            if (consumed.y == 0f) edgeSpeed = 0f
            offset += consumed
            displacement += consumed
        }
        val visible = grid.layoutInfo.visibleItemsInfo
        if (sections.size > 1) {
            destination = crossGroupDrop(grid.layoutInfo, x, y)
            if (destination != null) return
        }
        if (tile == null || origin == null) return
        val target = bookmarkDropTarget(visible, firstTile, count, x, y) ?: return
        val next = target.index - firstTile
        if (next == index || !model.moveBookmark(index, next, groupId)) return
        val first = grid.firstVisibleItemIndex
        if (tile.index == first || target.index == first) {
            grid.requestScrollToItem(first, grid.firstVisibleItemScrollOffset)
        }
        candidate = model.bookmarkBoardsLiveData.value
        offset = beforeScroll + Offset((origin.x - target.offset.x).toFloat(), (origin.y - target.offset.y).toFloat())
        index = next
    }

    fun aimAtRelease(layout: LazyGridLayoutInfo, position: Offset) {
        if (count > 0) destination = crossGroupDrop(layout, position.x, position.y + layout.viewportStartOffset)
    }

    private fun crossGroupDrop(layout: LazyGridLayoutInfo, x: Float, y: Float): BookmarkDrop? {
        if (x < 0 || x >= layout.viewportSize.width || y < layout.viewportStartOffset || y >= layout.viewportEndOffset) {
            return null
        }
        // Resolve the row before the column. Classic labels can wrap, and a partial final row
        // has no LazyGridItemInfo at all for the unoccupied cells after its last board.
        // An empty last section has no tiles. Its heading owns the remaining visible space.
        val last = sections.last()
        val row = layout.visibleItemsInfo.firstOrNull {
            y >= it.offset.y && (y < it.offset.y + it.size.height ||
                (it.index == last.firstTile - 1 && last.boards.isEmpty()))
        } ?: return null
        val section = sections.firstOrNull { row.index in (it.firstTile - 1) until (it.firstTile + it.boards.size) }
            ?: return null
        val id = section.group.id
        if (id == groupId) return null
        if (row.index < section.firstTile) return BookmarkDrop(id, null)
        val tile = layout.visibleItemsInfo.firstOrNull {
            it.offset.y == row.offset.y && x >= it.offset.x && x < it.offset.x + it.size.width
        } ?: return BookmarkDrop(id, section.boards.size)
        val slot = tile.index - section.firstTile
        // A direct hit takes the card's slot. Leave a trailing zone to append even on a full row.
        val fromStart = if (rtl) tile.offset.x + tile.size.width - x else x - tile.offset.x
        val append = slot == section.boards.lastIndex && fromStart > tile.size.width * 0.75f
        return BookmarkDrop(id, if (append) slot + 1 else slot)
    }

    fun finish(commit: Boolean) {
        if (released) return
        released = true
        if (candidate !== model.bookmarkBoardsLiveData.value || groups != model.bookmarkGroups.value) return
        if (commit) destination?.let {
            model.transferBookmark(groups, snapshot, candidate, key, it)
            return
        }
        if (BookmarkOrder.hasSameOrder(snapshot, candidate)) return
        if (commit) {
            model.commitBookmarkReorder(snapshot)
        } else {
            // The original slot is about to be restored, so settle from total travel, not the last slot.
            offset = displacement
            model.cancelBookmarkReorder(snapshot, candidate)
        }
    }

    suspend fun animateLift() {
        animate(0f, 1f, animationSpec = folmeSpring(damping = 0.99f, response = 0.15f)) { fraction, _ ->
            lift = fraction
        }
    }

    suspend fun settle() {
        val start = offset
        val height = lift
        animate(1f, 0f, animationSpec = folmeSpring(damping = 0.9f, response = 0.30f)) { remaining, _ ->
            offset = start * remaining
            lift = height * remaining.coerceIn(0f, 1f)
        }
    }
}
