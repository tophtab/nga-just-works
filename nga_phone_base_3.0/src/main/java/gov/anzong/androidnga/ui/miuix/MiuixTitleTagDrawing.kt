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
        val boxes = layout()?.let { result ->
            val visibleLines = (0 until result.lineCount).map { line ->
                MiuixVisibleTextLine(
                    result.getLineStart(line),
                    result.getLineEnd(line, visibleEnd = true),
                )
            }
            ranges.flatMap { range ->
                MiuixTitleTagRanges.visibleLineSegments(range, visibleLines).flatMap { segment ->
                    // Keep separate visual runs for bidi text rather than filling their union.
                    val glyphBoxes = (segment.start until segment.end).map { offset ->
                        val glyph = result.getBoundingBox(offset)
                        MiuixTitleTagBox(glyph.left, glyph.top, glyph.right, glyph.bottom)
                    }
                    MiuixTitleTagGeometry.mergeGlyphBoxes(glyphBoxes)
                }
            }
        }.orEmpty()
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
