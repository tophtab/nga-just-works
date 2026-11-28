package com.justwen.androidnga.ui.compose.miuix

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Text

/**
 * Home More only. Keep WindowListPopup's placement, material, back/outside dismissal and animation;
 * replace rc01 ListPopupColumn's first-eight intrinsic cap and unconditional verticalScroll.
 */
@Composable
internal fun HomeOverflowLayout(content: @Composable () -> Unit) {
    var fits by remember { mutableStateOf(true) }
    Column(Modifier.focusGroup().semantics { isTraversalGroup = true }) {
        if (!fits) {
            // A non-focusable parent's stateDescription can be silent. Give the
            // physical fit boundary its own readable live node, without merging
            // the independent menu actions into a single accessibility target.
            Text(
                text = "窗口过小，无法完整显示所有菜单项；请放大窗口或减小字体",
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Layout(
            modifier = Modifier,
            content = content,
        ) { measurables, constraints ->
            val gap = 8.dp.roundToPx()
            val minimumRow = 44.dp.roundToPx()
            val naturalWidth = measurables.maxOfOrNull { it.maxIntrinsicWidth(Constraints.Infinity) } ?: 0
            val singleWidth = naturalWidth.coerceIn(200.dp.roundToPx(), 288.dp.roundToPx())
                .coerceAtMost(constraints.maxWidth)
            val pairedWidth = minOf(singleWidth, ((constraints.maxWidth - gap) / 2).coerceAtLeast(0))
            fun heights(width: Int) = measurables.map {
                maxOf(minimumRow, it.maxIntrinsicHeight(width))
            }
            val geometry = homeOverflowGeometry(
                singleHeights = heights(singleWidth),
                pairedHeights = heights(pairedWidth),
                singleWidth = singleWidth,
                pairedWidth = pairedWidth,
                availableWidth = constraints.maxWidth,
                availableHeight = constraints.maxHeight,
                gap = gap,
            )
            // Unbounded vertical measurement is deliberate: a clipped row is never evidence of fit.
            val placeables = measurables.map {
                it.measure(Constraints(minWidth = geometry.columnWidth, maxWidth = geometry.columnWidth,
                    minHeight = minimumRow, maxHeight = Constraints.Infinity))
            }
            val firstHeight = placeables.take(geometry.splitIndex).sumOf { it.height }
            val secondHeight = placeables.drop(geometry.splitIndex).sumOf { it.height }
            val actualHeight = maxOf(firstHeight, secondHeight)
            fits = geometry.fits && actualHeight <= constraints.maxHeight
            val width = geometry.columnWidth * geometry.columns + if (geometry.columns == 2) gap else 0
            // An impossible physical viewport remains explicitly !fits; no rows are discarded and no
            // hidden scrolling surface is substituted. The popup host still owns viewport clipping.
            layout(constraints.constrainWidth(width), constraints.constrainHeight(actualHeight)) {
                var y = 0
                placeables.forEachIndexed { index, item ->
                    if (index == geometry.splitIndex) y = 0
                    val column = if (index < geometry.splitIndex) 0 else 1
                    item.placeRelative(column * (geometry.columnWidth + gap), y)
                    y += item.height
                }
            }
        }
    }
}
