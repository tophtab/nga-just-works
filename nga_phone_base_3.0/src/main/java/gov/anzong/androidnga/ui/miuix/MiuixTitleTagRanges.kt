package gov.anzong.androidnga.ui.miuix

/** UTF-16 offsets used by Android and Compose text layout APIs. */
internal data class MiuixTitleTagRange(val start: Int, val end: Int)

/** Visible part of one laid-out line; its end should exclude hidden ellipsis overflow. */
internal data class MiuixVisibleTextLine(val start: Int, val end: Int)

/** Pure parsing and line clipping for Miuix-only title label backgrounds. */
internal object MiuixTitleTagRanges {
    fun parse(text: String): List<MiuixTitleTagRange> {
        val ranges = mutableListOf<MiuixTitleTagRange>()
        var start = -1
        var depth = 0
        var nested = false
        text.forEachIndexed { index, character ->
            when (character) {
                '[' -> {
                    if (depth == 0) {
                        start = index
                        nested = false
                    } else {
                        nested = true
                    }
                    depth++
                }
                ']' -> if (depth > 0) {
                    depth--
                    if (depth == 0 && !nested) ranges += MiuixTitleTagRange(start, index + 1)
                }
            }
        }
        return ranges
    }

    // Null marks reply content. Top-level rows include appended type/sub-board labels.
    fun subjectRanges(title: String, subjectLength: Int?): List<MiuixTitleTagRange> {
        if (subjectLength == null || subjectLength <= 0) return emptyList()
        return parse(title.take(subjectLength.coerceAtMost(title.length)))
    }

    fun visibleLineSegments(
        range: MiuixTitleTagRange,
        lines: List<MiuixVisibleTextLine>,
    ): List<MiuixTitleTagRange> = lines.mapNotNull { line ->
        val start = maxOf(range.start, line.start)
        val end = minOf(range.end, line.end)
        if (start < end) MiuixTitleTagRange(start, end) else null
    }
}
