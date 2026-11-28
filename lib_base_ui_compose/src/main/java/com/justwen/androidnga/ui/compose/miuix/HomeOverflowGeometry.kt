package com.justwen.androidnga.ui.compose.miuix

/** Pixel geometry for the home-only, non-scrolling overflow. Heights include real text wrapping. */
internal data class HomeOverflowGeometry(
    val columnWidth: Int,
    val splitIndex: Int,
    val columns: Int,
    val height: Int,
    val fits: Boolean,
)

internal fun homeOverflowGeometry(
    singleHeights: List<Int>,
    pairedHeights: List<Int>,
    singleWidth: Int,
    pairedWidth: Int,
    availableWidth: Int,
    availableHeight: Int,
    gap: Int,
): HomeOverflowGeometry {
    require(singleHeights.size == pairedHeights.size)
    require(singleHeights.all { it >= 0 } && pairedHeights.all { it >= 0 })
    val fullHeight = singleHeights.sum()
    val single = HomeOverflowGeometry(singleWidth, singleHeights.size, 1, fullHeight,
        singleWidth <= availableWidth && fullHeight <= availableHeight)
    if (single.fits) return single
    if (pairedWidth <= 0 || pairedWidth * 2 + gap > availableWidth) return single

    // A contiguous split preserves menu order: read down the first column, then the second.
    // Evaluate actual wrapped heights at the paired width, never a count * nominal row height.
    var leftHeight = 0
    val pairedTotal = pairedHeights.sum()
    var bestSplit = 0
    var bestHeight = Int.MAX_VALUE
    for (split in 1 until pairedHeights.size) {
        leftHeight += pairedHeights[split - 1]
        val height = maxOf(leftHeight, pairedTotal - leftHeight)
        if (height < bestHeight) {
            bestHeight = height
            bestSplit = split
        }
    }
    return if (bestSplit > 0 && bestHeight <= availableHeight) {
        HomeOverflowGeometry(pairedWidth, bestSplit, 2, bestHeight, true)
    } else single // Explicit physical boundary: no truncation, fake fit, or scroll fallback.
}
