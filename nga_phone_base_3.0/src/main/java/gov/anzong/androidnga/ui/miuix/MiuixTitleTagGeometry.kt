package gov.anzong.androidnga.ui.miuix

/** Pure pixel geometry; values come from the real text layout, not a separate text measurer. */
internal data class MiuixTitleTagBox(val left: Float, val top: Float, val right: Float, val bottom: Float)

internal object MiuixTitleTagGeometry {
    /** Merge touching glyph boxes for a single tag/line; keep disjoint bidi runs separate. */
    fun mergeGlyphBoxes(boxes: List<MiuixTitleTagBox>): List<MiuixTitleTagBox> {
        val merged = mutableListOf<MiuixTitleTagBox>()
        boxes.asSequence()
            .filter { it.right > it.left && it.bottom > it.top }
            .sortedBy { it.left }
            .forEach { box ->
                val previous = merged.lastOrNull()
                if (previous != null && box.left <= previous.right) {
                    merged[merged.lastIndex] = MiuixTitleTagBox(
                        previous.left,
                        minOf(previous.top, box.top),
                        maxOf(previous.right, box.right),
                        maxOf(previous.bottom, box.bottom),
                    )
                } else {
                    merged += box
                }
            }
        return merged
    }
}
