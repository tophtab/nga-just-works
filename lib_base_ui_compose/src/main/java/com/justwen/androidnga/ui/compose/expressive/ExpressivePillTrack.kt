package com.justwen.androidnga.ui.compose.expressive

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.classic.CLASSIC_LONG_PRESS_REPEAT_MS
import com.justwen.androidnga.ui.compose.classic.longPressRepeatable
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

private val TrackHorizontalMargin = 12.dp
private val TrackVerticalMargin = 4.dp
private val TrackInnerInset = 3.dp
private val TrackEdgeFadeWidth = 24.dp
private const val PaginationVisibleSlots = 5

internal data class PillTrackRange(val left: Float, val width: Float)

internal enum class ExpressivePaginationMode {
    FIXED_EQUAL,
    SCROLLABLE,
}

internal data class ExpressivePaginationLayout(
    val mode: ExpressivePaginationMode,
    val slotWidthDp: Float,
)

internal fun expressiveTabFocus(position: Float, index: Int): Float =
    (1f - abs(position - index)).coerceIn(0f, 1f)

internal fun expressiveFixedPillRange(
    position: Float,
    count: Int,
    innerWidth: Float,
    inset: Float,
    stretchFactor: Float = 0.14f,
): PillTrackRange {
    if (count <= 0 || innerWidth <= 0f) return PillTrackRange(inset, 0f)
    val clampedPos = position.coerceIn(0f, (count - 1).toFloat())
    val slotWidth = innerWidth / count
    val fraction = clampedPos - floor(clampedPos)
    val midSwipe = (1f - abs(fraction * 2f - 1f)).coerceIn(0f, 1f)
    val stretch = slotWidth * stretchFactor * midSwipe
    val pillWidth = (slotWidth + stretch).coerceAtMost(innerWidth)
    val rawLeft = inset + clampedPos * slotWidth - stretch * 0.5f
    val maxLeft = (inset + innerWidth - pillWidth).coerceAtLeast(inset)
    return PillTrackRange(rawLeft.coerceIn(inset, maxLeft), pillWidth)
}

internal fun expressiveInterpolatedPillRange(
    position: Float,
    bounds: Map<Int, Pair<Float, Float>>,
    count: Int,
    stretchFactor: Float = 0.14f,
): PillTrackRange? {
    if (count <= 0) return null
    val last = count - 1
    val clampedPos = position.coerceIn(0f, last.toFloat())
    val low = floor(clampedPos).toInt().coerceIn(0, last)
    val high = ceil(clampedPos).toInt().coerceIn(0, last)
    val (leftA, widthA) = bounds[low] ?: return null
    val (leftB, widthB) = bounds[high] ?: (leftA to widthA)
    val fraction = (clampedPos - low).coerceIn(0f, 1f)
    val midSwipe = (1f - abs(fraction * 2f - 1f)).coerceIn(0f, 1f)
    val baseLeft = leftA + (leftB - leftA) * fraction
    val baseWidth = widthA + (widthB - widthA) * fraction
    val stretch = baseWidth * stretchFactor * midSwipe
    val minLeft = bounds[0]?.first ?: leftA
    val lastBound = bounds[last]
    val maxRight = lastBound?.let { it.first + it.second } ?: (baseLeft + baseWidth)
    val pillWidth = (baseWidth + stretch).coerceAtMost((maxRight - minLeft).coerceAtLeast(0f))
    val maxLeft = (maxRight - pillWidth).coerceAtLeast(minLeft)
    return PillTrackRange((baseLeft - stretch * 0.5f).coerceIn(minLeft, maxLeft), pillWidth)
}

/**
 * Resolves numeric pagination geometry inside the inner pill track width to align with Classic's
 * 5-page bar proportion:
 * - 1..5 pages distribute evenly across the full capsule track;
 * - >5 pages keep each slot at `innerWidth / 5` so 5 pages equal the full capsule track width.
 */
internal fun resolveExpressivePaginationLayout(
    count: Int,
    innerWidthDp: Float,
): ExpressivePaginationLayout {
    val safeCount = count.coerceAtLeast(1)
    if (safeCount <= PaginationVisibleSlots) {
        val slot = if (innerWidthDp > 0f) innerWidthDp / safeCount else 64f
        return ExpressivePaginationLayout(ExpressivePaginationMode.FIXED_EQUAL, slot)
    }
    val scrollSlot = if (innerWidthDp > 0f) innerWidthDp / PaginationVisibleSlots else 64f
    return ExpressivePaginationLayout(
        mode = ExpressivePaginationMode.SCROLLABLE,
        slotWidthDp = scrollSlot,
    )
}

internal class ExpressivePillTrackScope(
    val positionProvider: () -> Float,
    val isDraggingAny: Boolean,
    val recordItemBounds: ((index: Int, left: Float, width: Float) -> Unit)?,
)

internal val LocalExpressivePillTrackScope = staticCompositionLocalOf<ExpressivePillTrackScope?> { null }

/**
 * Unbroken Material 3 Expressive segmented pill track (`surfaceContainerHigh` capsule + solid
 * `primary` sliding pill) supporting fixed, scrollable, and drag-to-reorder tab items.
 */
@Composable
internal fun ExpressivePillTrackRow(
    tabCount: Int,
    selectedIndex: Int,
    fixed: Boolean,
    containerColor: Color,
    contentColor: Color,
    height: Dp = 48.dp,
    fillTrackWidth: Boolean = fixed,
    pagerPositionProvider: (() -> Float)? = null,
    isDraggingAny: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (tabCount <= 0) return
    val safeSelected = selectedIndex.coerceIn(0, tabCount - 1)
    val scheme = MaterialTheme.colorScheme
    val trackColor = scheme.surfaceContainerHigh
    val pillColor = if (isDraggingAny) scheme.primary.copy(alpha = 0.20f) else scheme.primary
    val animatedPositionState = animateFloatAsState(
        targetValue = if (pagerPositionProvider == null || isDraggingAny) safeSelected.toFloat() else 0f,
        animationSpec = ExpressiveMotion.spatialSpring(),
        label = "expressivePillTrackPos",
    )
    val currentProvider by rememberUpdatedState(pagerPositionProvider)
    val currentCount by rememberUpdatedState(tabCount)
    val currentDragging by rememberUpdatedState(isDraggingAny)
    val positionProvider: () -> Float = remember(animatedPositionState) {
        {
            val maxIndex = (currentCount - 1).coerceAtLeast(0).toFloat()
            val raw = if (currentDragging) animatedPositionState.value else {
                currentProvider?.invoke() ?: animatedPositionState.value
            }
            raw.coerceIn(0f, maxIndex)
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = containerColor,
        contentColor = contentColor,
        shadowElevation = 0.dp,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .padding(horizontal = TrackHorizontalMargin, vertical = TrackVerticalMargin),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .then(if (fillTrackWidth) Modifier.fillMaxWidth() else Modifier)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(trackColor)
                    .padding(TrackInnerInset),
            ) {
                if (fixed) {
                    val scope = remember(positionProvider, isDraggingAny) {
                        ExpressivePillTrackScope(
                            positionProvider = positionProvider,
                            isDraggingAny = isDraggingAny,
                            recordItemBounds = null,
                        )
                    }
                    CompositionLocalProvider(LocalExpressivePillTrackScope provides scope) {
                        EqualWidthPillLayout(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .drawBehind {
                                    val range = expressiveFixedPillRange(
                                        position = positionProvider(),
                                        count = tabCount,
                                        innerWidth = size.width,
                                        inset = 0f,
                                        stretchFactor = if (isDraggingAny) 0f else 0.14f,
                                    )
                                    val radius = size.height / 2f
                                    drawRoundRect(
                                        color = pillColor,
                                        topLeft = Offset(range.left, 0f),
                                        size = Size(range.width, size.height),
                                        cornerRadius = CornerRadius(radius, radius),
                                    )
                                },
                            content = content,
                        )
                    }
                } else {
                    val scrollState = rememberScrollState()
                    val tabBounds = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
                    var viewportWidth by remember { mutableIntStateOf(0) }
                    var initialCentered by remember { mutableStateOf(false) }
                    LaunchedEffect(tabCount) { tabBounds.keys.retainAll(0 until tabCount) }

                    if (pagerPositionProvider != null) {
                        LaunchedEffect(scrollState, tabCount) {
                            snapshotFlow { Triple(positionProvider(), tabBounds.size, viewportWidth) }
                                .distinctUntilChanged()
                                .collect { (pos, _, vw) ->
                                    if (vw <= 0 || currentDragging) return@collect
                                    val range = expressiveInterpolatedPillRange(
                                        position = pos,
                                        bounds = tabBounds,
                                        count = tabCount,
                                        stretchFactor = 0f,
                                    ) ?: return@collect
                                    val target = (range.left + range.width / 2f - vw / 2f)
                                        .roundToInt()
                                        .coerceIn(0, scrollState.maxValue)
                                    initialCentered = true
                                    scrollState.scrollTo(target)
                                }
                        }
                    }

                    val selectedBounds = tabBounds[safeSelected]
                    LaunchedEffect(safeSelected, selectedBounds, viewportWidth, tabCount, isDraggingAny) {
                        val (left, width) = selectedBounds ?: return@LaunchedEffect
                        if (viewportWidth <= 0) return@LaunchedEffect
                        if (pagerPositionProvider != null && !isDraggingAny && initialCentered) return@LaunchedEffect
                        val target = (left + width / 2f - viewportWidth / 2f)
                            .roundToInt()
                            .coerceIn(0, scrollState.maxValue)
                        if (!initialCentered) {
                            initialCentered = true
                            scrollState.scrollTo(target)
                        } else {
                            scrollState.animateScrollTo(target)
                        }
                    }

                    val scope = remember(positionProvider, isDraggingAny, tabBounds) {
                        ExpressivePillTrackScope(
                            positionProvider = positionProvider,
                            isDraggingAny = isDraggingAny,
                            recordItemBounds = { idx, left, width -> tabBounds[idx] = left to width },
                        )
                    }
                    Box(
                        modifier = Modifier
                            .then(if (fillTrackWidth) Modifier.fillMaxSize() else Modifier.fillMaxHeight())
                            .clip(CircleShape)
                            .onSizeChanged { viewportWidth = it.width }
                            .expressiveHorizontalEdgeFade(scrollState, trackColor),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxHeight()
                                .horizontalScroll(scrollState)
                                .drawBehind {
                                    val range = expressiveInterpolatedPillRange(
                                        position = positionProvider(),
                                        bounds = tabBounds,
                                        count = tabCount,
                                        stretchFactor = if (isDraggingAny) 0f else 0.14f,
                                    ) ?: return@drawBehind
                                    val radius = size.height / 2f
                                    drawRoundRect(
                                        color = pillColor,
                                        topLeft = Offset(range.left, 0f),
                                        size = Size(range.width, size.height),
                                        cornerRadius = CornerRadius(radius, radius),
                                    )
                                },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CompositionLocalProvider(LocalExpressivePillTrackScope provides scope) {
                                content()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ExpressivePillTrackTabBar(
    tabs: List<String>,
    safeSelected: Int,
    useFixed: Boolean,
    height: Dp,
    containerColor: Color,
    contentColor: Color,
    fontSize: TextUnit,
    onSelectTab: (Int) -> Unit,
    onSelectedTabLongPressRepeat: (() -> Unit)?,
    repeatIntervalMs: Long,
    pagerPositionProvider: (() -> Float)?,
    compactPagination: Boolean = false,
    modifier: Modifier = Modifier,
) {
    if (tabs.isEmpty()) return
    val resolvedHeight = maxOf(height, 48.dp)
    val renderTrack: @Composable (
        fixed: Boolean,
        fillWidth: Boolean,
        minItemWidth: Dp,
        itemPadding: Dp,
        trackModifier: Modifier,
    ) -> Unit = { isFixed, fillWidth, minItemWidth, itemPadding, trackModifier ->
        ExpressivePillTrackRow(
            tabCount = tabs.size,
            selectedIndex = safeSelected,
            fixed = isFixed,
            containerColor = containerColor,
            contentColor = contentColor,
            height = resolvedHeight,
            fillTrackWidth = fillWidth,
            pagerPositionProvider = pagerPositionProvider,
            modifier = trackModifier,
        ) {
            tabs.forEachIndexed { index, label ->
                ExpressivePillTrackItem(
                    label = label,
                    index = index,
                    selected = index == safeSelected,
                    fontSize = fontSize,
                    tabularNumerals = compactPagination,
                    horizontalPadding = itemPadding,
                    onClick = { onSelectTab(index) },
                    onLongPressRepeat = if (index == safeSelected) onSelectedTabLongPressRepeat else null,
                    repeatIntervalMs = repeatIntervalMs,
                    modifier = Modifier
                        .fillMaxHeight()
                        .then(if (isFixed) Modifier else Modifier.widthIn(min = minItemWidth)),
                )
            }
        }
    }

    if (!compactPagination) {
        renderTrack(useFixed, useFixed, 56.dp, if (useFixed) 10.dp else 14.dp, modifier)
        return
    }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val innerWidthDp = (maxWidth - TrackHorizontalMargin * 2 - TrackInnerInset * 2).value.coerceAtLeast(0f)
        val layout = resolveExpressivePaginationLayout(tabs.size, innerWidthDp)
        val isFixed = layout.mode == ExpressivePaginationMode.FIXED_EQUAL
        renderTrack(isFixed, true, layout.slotWidthDp.dp, 8.dp, Modifier)
    }
}

@Composable
internal fun ExpressivePillTrackItem(
    label: String,
    index: Int,
    selected: Boolean,
    fontSize: TextUnit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    dragging: Boolean = false,
    tabularNumerals: Boolean = false,
    horizontalPadding: Dp = 14.dp,
    onLongPressRepeat: (() -> Unit)? = null,
    repeatIntervalMs: Long = CLASSIC_LONG_PRESS_REPEAT_MS,
) {
    val scheme = MaterialTheme.colorScheme
    val scope = LocalExpressivePillTrackScope.current
    val focus by remember(index, scope, dragging, selected) {
        derivedStateOf {
            when {
                dragging -> 1f
                scope == null -> if (selected) 1f else 0f
                scope.isDraggingAny -> 0f
                else -> expressiveTabFocus(scope.positionProvider(), index)
            }
        }
    }
    val labelColor = lerp(scheme.onSurfaceVariant, scheme.onPrimary, focus)
    val clickModifier = Modifier.longPressRepeatable(
        onClick = onClick,
        onLongPressRepeat = onLongPressRepeat,
        role = Role.Tab,
        repeatIntervalMs = repeatIntervalMs,
        indication = ripple(bounded = true, color = if (selected || dragging) scheme.onPrimary else scheme.primary),
    )
    val boundsModifier = if (scope?.recordItemBounds != null) {
        Modifier.onPlaced { coords ->
            scope.recordItemBounds.invoke(index, coords.positionInParent().x, coords.size.width.toFloat())
        }
    } else {
        Modifier
    }

    Box(
        modifier = boundsModifier
            .then(modifier)
            .clip(CircleShape)
            .then(if (dragging) Modifier.background(scheme.primary, CircleShape) else Modifier)
            .then(clickModifier)
            .padding(horizontal = horizontalPadding),
        contentAlignment = Alignment.Center,
    ) {
        val baseStyle = LocalTextStyle.current
        Text(
            text = label,
            color = labelColor,
            fontSize = fontSize,
            fontWeight = if (focus > 0.45f) FontWeight.Bold else FontWeight.Medium,
            style = if (tabularNumerals) baseStyle.copy(fontFeatureSettings = "tnum") else baseStyle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun EqualWidthPillLayout(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val count = measurables.size
        if (count == 0) return@Layout layout(constraints.minWidth, constraints.minHeight) {}
        val totalWidth = constraints.maxWidth
        val baseWidth = totalWidth / count
        val remainder = totalWidth % count
        val placeables = measurables.mapIndexed { idx, measurable ->
            val slotWidth = baseWidth + if (idx < remainder) 1 else 0
            measurable.measure(Constraints.fixed(slotWidth, constraints.maxHeight))
        }
        layout(totalWidth, constraints.maxHeight) {
            var x = 0
            placeables.forEach { placeable ->
                placeable.placeRelative(x, 0)
                x += placeable.width
            }
        }
    }
}

private fun Modifier.expressiveHorizontalEdgeFade(
    scrollState: ScrollState,
    trackColor: Color,
): Modifier = drawWithContent {
    drawContent()
    val maxScroll = scrollState.maxValue
    if (maxScroll <= 0) return@drawWithContent
    val fadeWidth = minOf(TrackEdgeFadeWidth.toPx(), size.width * 0.16f)
    if (fadeWidth <= 0f) return@drawWithContent

    val leftAlpha = (scrollState.value / fadeWidth).coerceIn(0f, 1f)
    if (leftAlpha > 0.01f) {
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(trackColor.copy(alpha = leftAlpha), Color.Transparent),
                startX = 0f,
                endX = fadeWidth,
            ),
            topLeft = Offset.Zero,
            size = Size(fadeWidth, size.height),
        )
    }
    val remaining = (maxScroll - scrollState.value).coerceAtLeast(0)
    val rightAlpha = (remaining / fadeWidth).coerceIn(0f, 1f)
    if (rightAlpha > 0.01f) {
        val startX = size.width - fadeWidth
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, trackColor.copy(alpha = rightAlpha)),
                startX = startX,
                endX = size.width,
            ),
            topLeft = Offset(startX, 0f),
            size = Size(fadeWidth, size.height),
        )
    }
}
