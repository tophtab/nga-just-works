package gov.anzong.androidnga.ui.miuix

import com.justwen.androidnga.ui.compose.expressive.READER_PAGINATION_VISIBLE_SLOTS
import kotlin.math.floor
import kotlin.math.roundToInt

/** Immutable presentation target. It never navigates the reader or writes on animation completion. */
internal data class ReaderPaginationSelection(
    val pages: List<String> = emptyList(),
    val selected: Int = 0,
    val animate: Boolean = false,
    /** Only source/restore changes replace the strip; clicks retarget its existing animation. */
    val snapGeneration: Long = 0,
) {
    fun withPages(value: List<String>): ReaderPaginationSelection =
        if (value == pages) this else copy(pages = value.toList(), animate = false, snapGeneration = snapGeneration + 1)

    fun syncSelected(index: Int): ReaderPaginationSelection =
        if (index == selected) this else copy(selected = index, animate = false, snapGeneration = snapGeneration + 1)

    fun selectFromUser(index: Int): ReaderPaginationSelection =
        if (index !in pages.indices || index == selected) this else copy(selected = index, animate = true)
}

/** Logical-start offset, matching LazyRow/Modifier.offset in both LTR and RTL. */
internal fun readerTabIndicatorOffset(
    position: Float,
    anchorIndex: Int,
    anchorOffset: Int,
    tabWidth: Int,
    spacing: Int,
): Float = anchorOffset + (position - anchorIndex) * (tabWidth + spacing)

/** Record the target before suspension, never from an old animation's completion. */
internal class ReaderPaginationMotionTarget(initialIndex: Int) {
    private var target = initialIndex

    fun shouldAnimate(index: Int, fromUser: Boolean): Boolean {
        val changed = index != target
        target = index
        return changed && fromUser
    }
}

/**
 * Resolves Miuix reader page tab pixel width to keep the same 5-page viewport proportion as
 * Classic and Expressive:
 * - 1..5 pages distribute evenly across [available] (accounting for [spacing] between tabs);
 * - >5 pages size each slot so 5 pages plus 4 gaps fit cleanly within [available].
 */
internal fun readerTabWidth(
    count: Int,
    available: Int,
    spacing: Float,
    fallback: Float = 64f,
): Int {
    if (count <= 0 || available <= 0) return fallback.roundToInt().coerceAtLeast(1)
    val visibleSlots = count.coerceAtMost(READER_PAGINATION_VISIBLE_SLOTS)
    val gaps = (visibleSlots - 1) * spacing
    val contentWidth = available - gaps
    if (contentWidth <= 0f) return fallback.roundToInt().coerceAtLeast(1)
    return floor(contentWidth / visibleSlots).toInt().coerceAtLeast(1)
}
