package gov.anzong.androidnga.ui.miuix

import com.justwen.androidnga.ui.compose.expressive.READER_PAGINATION_VISIBLE_SLOTS
import kotlin.math.floor
import kotlin.math.roundToInt

/** Immutable presentation target. It never navigates the reader or writes on animation completion. */
internal data class ReaderPaginationSelection(
    val pages: List<String> = emptyList(),
    val selected: Int = 0,
    /** Only source/restore changes replace the strip and its scroll owner. */
    val snapGeneration: Long = 0,
) {
    fun withPages(value: List<String>): ReaderPaginationSelection =
        if (value == pages) this else copy(pages = value.toList(), snapGeneration = snapGeneration + 1)

    fun syncSelected(index: Int): ReaderPaginationSelection =
        if (index == selected) this else copy(selected = index, snapGeneration = snapGeneration + 1)

    /** A settled swipe or same-thread jump moves the existing strip, not a new data source. */
    fun followReader(labels: List<String>, index: Int): ReaderPaginationSelection =
        if (labels == pages) selectFromUser(index) else withPages(labels).syncSelected(index)

    fun selectFromUser(index: Int): ReaderPaginationSelection =
        if (index !in pages.indices || index == selected) this else copy(selected = index)
}

internal data class ReaderPaginationViewport(val firstVisibleIndex: Int, val scrollOffsetPx: Int)

internal fun readerPagerPosition(currentPage: Int, currentPageOffsetFraction: Float): Float =
    currentPage + currentPageOffsetFraction

/** Prefer a centered odd-sized viewport when five labels no longer fit. */
internal fun readerVisibleSlots(count: Int, available: Int, gap: Int, minWidth: Int): Int {
    val preferred = count.coerceIn(1, READER_PAGINATION_VISIBLE_SLOTS)
    val fits = ((available + gap) / (minWidth + gap).coerceAtLeast(1)).coerceAtLeast(1)
    return when {
        fits >= preferred -> preferred
        fits >= 3 -> 3
        else -> 1
    }
}

/** Keep the selected label centered during fractional swipes. */
internal fun readerPaginationViewport(
    position: Float,
    pageCount: Int,
    tabWidthPx: Int,
    spacingPx: Int,
    slots: Int = READER_PAGINATION_VISIBLE_SLOTS,
): ReaderPaginationViewport {
    val count = pageCount.coerceAtLeast(0)
    val visible = count.coerceAtMost(slots)
    if (count == 0 || count <= visible || tabWidthPx <= 0) return ReaderPaginationViewport(0, 0)
    val current = (if (position.isFinite()) position else 0f).coerceIn(0f, (count - 1).toFloat())
    val centerOffset = (visible - 1) / 2f
    val targetScroll = (current - centerOffset).coerceAtLeast(0f)
    val first = floor(targetScroll).toInt().coerceAtMost(count - visible)
    val fraction = if (first == count - visible) 0f else targetScroll - first
    return ReaderPaginationViewport(first, (fraction * (tabWidthPx + spacingPx)).roundToInt())
}

/** Logical-start offset, matching LazyRow/Modifier.offset in both LTR and RTL. */
internal fun readerTabIndicatorOffset(
    position: Float,
    anchorIndex: Int,
    anchorOffset: Int,
    tabWidth: Int,
    spacing: Int,
): Float = anchorOffset + (position - anchorIndex) * (tabWidth + spacing)

/** Distribute the measured slots evenly, rounding down so the outer edge is never clipped. */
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
