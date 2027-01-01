package gov.anzong.androidnga.ui.miuix

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp

/**
 * A paint-only underlay for one Text: no replacement spans, inline children, remeasurement,
 * extra text nodes or pointer handlers. The Text still owns wrapping, spans and semantics.
 */
internal fun Modifier.miuixTitleTagBackgrounds(
    layout: () -> TextLayoutResult?,
    ranges: List<MiuixTitleTagRange>,
    color: Color,
): Modifier {
    if (ranges.isEmpty()) return this
    return drawWithCache {
        val boxes = layout()?.tagBoxes(ranges).orEmpty()
        val radius = CornerRadius(4.dp.toPx())
        onDrawBehind {
            // Do not paint outside the Text viewport or behind clipped/ellipsized overflow.
            clipRect {
                boxes.forEach { box ->
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(box.left, box.top),
                        size = Size(box.right - box.left, box.bottom - box.top),
                        cornerRadius = radius,
                    )
                }
            }
        }
    }
}

private fun TextLayoutResult.tagBoxes(ranges: List<MiuixTitleTagRange>): List<MiuixTitleTagBox> {
    // Parsed ranges are in text order. The title may wrap even when all its tags fit on line one.
    if (lineCount > 0 && !isLineEllipsized(0) && ranges.last().end <= getLineEnd(0, visibleEnd = true)) {
        return ranges.map { range ->
            MiuixTitleTagGeometry.contiguousBox(range) { getBoundingBox(it) } ?: return visibleTagBoxes(ranges)
        }
    }
    return visibleTagBoxes(ranges)
}

private fun TextLayoutResult.visibleTagBoxes(ranges: List<MiuixTitleTagRange>): List<MiuixTitleTagBox> {
    val visibleLines = List(lineCount) { line ->
        MiuixVisibleTextLine(getLineStart(line), getLineEnd(line, visibleEnd = true))
    }
    return ranges.flatMap { range ->
        MiuixTitleTagRanges.visibleLineSegments(range, visibleLines).flatMap { segment ->
            val glyphBoxes = (segment.start until segment.end).map { offset ->
                val glyph = getBoundingBox(offset)
                MiuixTitleTagBox(glyph.left, glyph.top, glyph.right, glyph.bottom)
            }
            MiuixTitleTagGeometry.mergeGlyphBoxes(glyphBoxes)
        }
    }
}
