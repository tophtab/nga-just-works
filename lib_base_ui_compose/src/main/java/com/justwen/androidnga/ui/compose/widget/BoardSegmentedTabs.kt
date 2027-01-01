package com.justwen.androidnga.ui.compose.widget

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.miuix.isMiuixComposition
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

// Same dimensions as GlassSegmentedTabRowDefaults. Keep the API 33 renderer out of old devices.
val BoardSegmentHeight = 34.dp
val BoardSegmentGap = 8.dp
private val TrackInset = 3.dp

/** A neutral overlay on the sampled glass, including dynamically tinted themes. */
@Composable
internal fun boardIndicatorColor() = if (MiuixTheme.colorScheme.background.luminance() < .5f) {
    Color.White.copy(alpha = .133f)
} else {
    Color.Black.copy(alpha = .04f)
}

private fun Modifier.boardSegmentGutters() = fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)

@Composable
private fun Modifier.boardSegmentPanel(): Modifier {
    val scheme = MiuixTheme.colorScheme
    val dark = scheme.background.luminance() < .5f
    val fallback = Modifier.shadow(4.dp, CircleShape)
        .background(if (dark) scheme.surfaceContainer else Color.White)
    val track = if (Build.VERSION.SDK_INT >= 33) Modifier.boardGlassTrack(fallback) else fallback
    return then(track).padding(TrackInset)
}

/** The same segmented surface for a static heading or a continuously moving pager indicator. */
@Composable
fun Modifier.boardSegmentTrack(contentHeight: Dp = BoardSegmentHeight): Modifier =
    boardSegmentGutters().boardSegmentPanel().height(contentHeight.coerceAtLeast(BoardSegmentHeight)).clip(CircleShape)

@Composable
fun Modifier.boardSegmentIndicator(): Modifier = background(boardIndicatorColor(), CircleShape)

/** Discrete board and search tabs own their own selection and gesture handling. */
@Composable
fun SharedMiuixTabRow(
    titles: List<String>,
    keys: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    animationToken: Any? = null,
    onSelectionReady: ((Int, Any?) -> Unit)? = null,
    subBoard: Boolean = false,
    onLongClick: ((Int) -> Unit)? = null,
) {
    if (!isMiuixComposition || titles.size != keys.size || selectedIndex !in titles.indices) return
    val scheme = MiuixTheme.colorScheme
    val normal = MiuixTheme.textStyles.body2
    val selected = MiuixTheme.textStyles.subtitle
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val minimum = remember(titles, measurer, selected, normal, density) {
        with(density) {
            val label = titles.maxOf { text ->
                maxOf(
                    measurer.measure(text, selected, maxLines = 1).size.width,
                    measurer.measure(text, normal, maxLines = 1).size.width,
                )
            }
            maxOf(TabRowDefaults.TabRowMinWidth, label.toDp() + 32.dp)
        }
    }
    BoxWithConstraints(
        modifier.boardSegmentGutters()
            .semantics { collectionInfo = CollectionInfo(1, titles.size) },
    ) {
        val slot = (maxWidth - TrackInset * 2 - BoardSegmentGap * (titles.size - 1)) / titles.size
        val fits = slot >= minimum
        // The stock spring exposes no completion signal. Keep one measured indicator on
        // sub-boards, even when a relabel or a backdrop change would swap renderers.
        if (!subBoard && onLongClick == null && onSelectionReady == null && Build.VERSION.SDK_INT >= 33 && fits) {
            if (renderGlassSegments(titles, selectedIndex, onSelect)) return@BoxWithConstraints
        }

        // A three-way strip can reclaim the text gutters before ellipsizing a long title.
        // Larger sets that don't fit retain the existing horizontally scrolling track.
        val equalSlots = subBoard && (titles.size == 3 || fits)
        val layoutDirection = LocalLayoutDirection.current
        var dragPreview by remember(keys, equalSlots, layoutDirection) { mutableStateOf<Int?>(null) }
        val currentSelect by rememberUpdatedState(onSelect)
        val drag = if (!equalSlots) Modifier else Modifier.pointerInput(keys, layoutDirection) {
            detectHorizontalDragGestures(
                onDragCancel = { dragPreview = null },
                onDragEnd = {
                    val target = dragPreview
                    dragPreview = null
                    target?.let(currentSelect)
                },
                onHorizontalDrag = { change, _ ->
                    change.consume()
                    val x = if (layoutDirection == LayoutDirection.Rtl) size.width - change.position.x else change.position.x
                    val step = (size.width + BoardSegmentGap.toPx()) / keys.size
                    dragPreview = (x / step).toInt().coerceIn(keys.indices)
                },
            )
        }
        val colors = MiuixTabColors(
            track = Color.Transparent,
            selectedBackground = boardIndicatorColor(),
            selectedContent = scheme.onBackground,
            unselectedContent = scheme.onSurfaceVariantSummary,
            cornerRadius = BoardSegmentHeight / 2,
            textStyle = normal,
            selectedTextStyle = selected,
        )
        MiuixReorderableTabRow(
            selectedTabIndex = dragPreview ?: selectedIndex,
            tabs = colors,
            modifier = Modifier.boardSegmentPanel().then(drag),
            // A drag preview is visual only. Only the released target can own a pager ticket.
            animationToken = animationToken.takeIf { dragPreview == null },
            onAnimationFinished = onSelectionReady.takeIf { dragPreview == null },
            equalSlots = equalSlots,
            segmented = true,
        ) {
            titles.forEachIndexed { index, title ->
                key(keys[index]) {
                    MiuixTab(
                        title = title,
                        selected = index == selectedIndex,
                        dragging = false,
                        tabs = colors,
                        onClick = { onSelect(index) },
                    onLongClick = onLongClick?.let { edit -> { edit(index) } },
                        compactLabel = equalSlots && !fits,
                        modifier = when {
                            equalSlots -> Modifier.weight(1f)
                            fits -> Modifier.width(slot)
                            else -> Modifier
                        }.semantics {
                            collectionItemInfo = CollectionItemInfo(0, 1, index, 1)
                        },
                        index = index,
                        segmented = true,
                    )
                }
            }
        }
    }
}
