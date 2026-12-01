package gov.anzong.androidnga.ui.miuix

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

/** Equivalent to rc01's private calculateTabWidth; keep its minimum and viewport fill. */
internal fun readerTabWidth(count: Int, available: Int, min: Float, max: Float, spacing: Float): Int {
    if (count == 0) return min.roundToInt()
    val gaps = (count - 1) * spacing
    val contentWidth = available - gaps
    val ideal = if (contentWidth <= 0f) min else contentWidth / count
    return when {
        ideal < min -> min
        ideal > max && max * count + gaps >= available -> max
        else -> ideal
    }.roundToInt()
}
