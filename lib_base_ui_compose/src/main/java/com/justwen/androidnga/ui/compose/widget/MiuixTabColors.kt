package com.justwen.androidnga.ui.compose.widget

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.justwen.androidnga.ui.compose.miuix.isMiuixComposition
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.squircle.squircleClip

/** Miuix tab track height; with [MiuixTabRowTopPadding] the full row is 34dp. */
val MiuixTabTrackHeight = 32.dp
val MiuixTabRowTopPadding = 2.dp

/**
 * Miuix TabRow look for the shared reorderable tab row; null outside the Miuix appearance.
 * Matches Miuix TabRowDefaults: a rounded track in the surface colour, the selected tab as a
 * rounded block in surfaceContainer, selected text bold onBackground, others summary grey.
 */
@Immutable
internal class MiuixTabColors(
    val track: Color,
    val selectedBackground: Color,
    val selectedContent: Color,
    val unselectedContent: Color,
    val cornerRadius: Dp,
    val textStyle: TextStyle,
    val selectedTextStyle: TextStyle,
)

@Composable
internal fun rememberMiuixTabColors(): MiuixTabColors? {
    if (!isMiuixComposition) return null
    val colors = MiuixTheme.colorScheme
    val body = MiuixTheme.textStyles.body1
    return MiuixTabColors(
        track = colors.surface,
        selectedBackground = colors.surfaceContainer,
        selectedContent = colors.onBackground,
        unselectedContent = colors.onSurfaceVariantSummary,
        cornerRadius = TabRowDefaults.TabRowCornerRadius,
        textStyle = body.copy(fontWeight = FontWeight.Normal),
        selectedTextStyle = body.copy(fontWeight = FontWeight.Bold),
    )
}

/**
 * Horizontally scrolling Miuix-style tab track. The selected tab's block slides between tabs
 * and the row keeps the selected tab in view, as Miuix TabRow does; the tab items themselves
 * (with their reorder gestures) are supplied by [content].
 */
@Composable
internal fun MiuixReorderableTabRow(
    selectedTabIndex: Int,
    tabs: MiuixTabColors,
    modifier: Modifier = Modifier,
    animationToken: Any? = null,
    onAnimationFinished: ((Int, Any?) -> Unit)? = null,
    segmented: Boolean = false,
    equalSlots: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    // Left/width of every measured tab, in row coordinates, to place the sliding block.
    val bounds = remember { mutableStateMapOf<Int, Pair<Int, Int>>() }
    var viewport by remember { mutableIntStateOf(0) }
    val measured = bounds[selectedTabIndex]
    // positionInParent reports physical x, but the fixed row's offset is start-relative.
    val target = if (equalSlots && LocalLayoutDirection.current == LayoutDirection.Rtl && measured != null) {
        (viewport - measured.first - measured.second) to measured.second
    } else measured
    val indicator = rememberMiuixTabIndicator(selectedTabIndex, target, animationToken, onAnimationFinished)
    val left by indicator.left
    val width by indicator.width
    LaunchedEffect(selectedTabIndex, target, viewport, equalSlots) {
        if (equalSlots) return@LaunchedEffect
        val t = target ?: return@LaunchedEffect
        if (viewport > 0) {
            val centered = (t.first + t.second / 2 - viewport / 2).coerceIn(0, scroll.maxValue)
            scroll.animateScrollTo(centered)
        }
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (segmented) Modifier.height(BoardSegmentHeight)
                else Modifier.padding(start = 12.dp, end = 12.dp, top = MiuixTabRowTopPadding)
                    .height(MiuixTabTrackHeight).squircleClip(tabs.cornerRadius).background(tabs.track),
            )
            .onSizeChanged { viewport = it.width },
    ) {
        val rowWidth = if (equalSlots) Modifier.fillMaxWidth() else Modifier.horizontalScroll(scroll)
        Box(Modifier.fillMaxHeight().then(rowWidth)) {
            if (target != null && width > 0) {
                Box(
                    Modifier
                        .offset { IntOffset(left, 0) }
                        .width(with(density) { width.toDp() })
                        .fillMaxHeight()
                        .testTag("miuix-tab-indicator")
                        .then(if (segmented) Modifier.clip(CircleShape) else Modifier.squircleClip(tabs.cornerRadius))
                        .background(tabs.selectedBackground),
                )
            }
            Row(
                modifier = Modifier.fillMaxHeight(),
                horizontalArrangement = Arrangement.spacedBy(if (segmented) BoardSegmentGap else 0.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CompositionLocalProvider(LocalMiuixTabBounds provides bounds) {
                    content()
                }
            }
        }
    }
}

/** Receives each tab's position inside [MiuixReorderableTabRow]. */
internal val LocalMiuixTabBounds = staticCompositionLocalOf<MutableMap<Int, Pair<Int, Int>>?> { null }

/** One Miuix tab: centred label, bold when selected; the block behind it is drawn by the row. */
@Composable
internal fun MiuixTab(
    title: String,
    selected: Boolean,
    dragging: Boolean,
    tabs: MiuixTabColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    index: Int,
    segmented: Boolean = false,
    compactLabel: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    val bounds = LocalMiuixTabBounds.current
    val style = if (selected) tabs.selectedTextStyle else tabs.textStyle
    Box(
        modifier = modifier
            .fillMaxHeight()
            .widthIn(min = TabRowDefaults.TabRowMinWidth)
            .onPlaced { coordinates ->
                bounds?.set(index, coordinates.positionInParent().x.toInt() to coordinates.size.width)
            }
            .then(if (segmented) Modifier.clip(CircleShape) else Modifier.squircleClip(tabs.cornerRadius))
            .then(if (dragging) Modifier.background(tabs.selectedBackground) else Modifier)
            .semantics { role = Role.Tab; this.selected = selected }
            .then(
                if (onLongClick == null) Modifier.clickable(onClick = onClick)
                else Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick),
            )
            .padding(horizontal = if (compactLabel) 3.dp else 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = title,
            style = style,
            autoSize = if (compactLabel) remember(style.fontSize) {
                TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = style.fontSize)
            } else null,
            color = if (selected) tabs.selectedContent else tabs.unselectedContent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
