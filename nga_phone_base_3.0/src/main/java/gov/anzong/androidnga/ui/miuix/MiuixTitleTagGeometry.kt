package gov.anzong.androidnga.ui.miuix

import androidx.compose.ui.geometry.Rect

/** Pure pixel geometry; values come from the real text layout, not a separate text measurer. */
internal data class MiuixTitleTagBox(val left: Float, val top: Float, val right: Float, val bottom: Float)

internal object MiuixTitleTagGeometry {
    /** Only coalesce a contiguous run. Logical neighbours can be far apart in bidi text. */
    inline fun contiguousBox(range: MiuixTitleTagRange, glyphAt: (Int) -> Rect): MiuixTitleTagBox? {
        val first = glyphAt(range.start)
        if (first.isEmpty) return null
        var top = first.top
        var right = first.right
        var bottom = first.bottom
        for (offset in range.start + 1 until range.end) {
            val glyph = glyphAt(offset)
            if (glyph.isEmpty) continue
            if (glyph.left < first.left || glyph.left > right) return null
            top = minOf(top, glyph.top)
            right = maxOf(right, glyph.right)
            bottom = maxOf(bottom, glyph.bottom)
        }
        return MiuixTitleTagBox(first.left, top, right, bottom)
    }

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
