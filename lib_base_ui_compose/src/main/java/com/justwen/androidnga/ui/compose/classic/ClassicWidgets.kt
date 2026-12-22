package com.justwen.androidnga.ui.compose.classic

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Indication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.ripple
import com.justwen.androidnga.ui.compose.expressive.ExpressiveMotion
import com.justwen.androidnga.ui.compose.expressive.isExpressiveComposition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

internal data class PillTrackRange(val left: Float, val width: Float)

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
 * Classic Material 2 TabLayout bar matching 6.5.1 TabLayoutEx, and in Expressive mode
 * an unbroken segmented pill track (`surfaceContainerHigh` capsule + solid `primary` sliding pill)
 * that tracks [pagerPositionProvider] 1:1 during horizontal swipes.
 */
@Composable
fun ClassicTabBar(
    tabs: List<String>,
    selectedIndex: Int,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = ClassicDimens.tabBarHeight,
    fixedMaxCount: Int = 5,
    containerColor: Color = LocalClassicColors.current.toolbarBackground,
    contentColor: Color = LocalClassicColors.current.toolbarText,
    indicatorColor: Color = LocalClassicColors.current.accent,
    fontSize: TextUnit = ClassicTextStyles.subtitle.fontSize,
    selectedFontWeight: FontWeight = FontWeight.Medium,
    minTabWidth: Dp = 64.dp,
    bottomDividerColor: Color = Color.Transparent,
    shadowElevation: Dp = ClassicDimens.toolbarElevation,
    onSelectedTabLongPressRepeat: (() -> Unit)? = null,
    repeatIntervalMs: Long = CLASSIC_LONG_PRESS_REPEAT_MS,
    pagerPositionProvider: (() -> Float)? = null,
) {
    if (tabs.isEmpty()) return
    val expressive = isExpressiveComposition
    val useFixed = tabs.size <= fixedMaxCount
    val safeSelected = selectedIndex.coerceIn(0, tabs.lastIndex)
    val currentLongPress by rememberUpdatedState(onSelectedTabLongPressRepeat)

    if (expressive) {
        ExpressivePillTrackTabBar(
            tabs = tabs,
            safeSelected = safeSelected,
            useFixed = useFixed,
            height = maxOf(height, 48.dp),
            containerColor = containerColor,
            contentColor = contentColor,
            fontSize = fontSize,
            onSelectTab = onSelectTab,
            onSelectedTabLongPressRepeat = if (onSelectedTabLongPressRepeat != null) {
                { currentLongPress?.invoke() }
            } else {
                null
            },
            repeatIntervalMs = repeatIntervalMs,
            pagerPositionProvider = pagerPositionProvider,
            modifier = modifier,
        )
        return
    }

    val dividerModifier = if (bottomDividerColor.alpha > 0f) {
        Modifier.drawBehind {
            val h = 1.dp.toPx()
            drawRect(
                color = bottomDividerColor,
                topLeft = Offset(0f, size.height - h),
                size = Size(size.width, h),
            )
        }
    } else {
        Modifier
    }
    val currentPositionProvider by rememberUpdatedState(pagerPositionProvider)
    val currentSelected by rememberUpdatedState(safeSelected)
    val currentTabCount by rememberUpdatedState(tabs.size)
    val indicatorPositionProvider: () -> Float = remember {
        {
            val maxIndex = (currentTabCount - 1).coerceAtLeast(0).toFloat()
            (currentPositionProvider?.invoke() ?: currentSelected.toFloat()).coerceIn(0f, maxIndex)
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = containerColor,
        contentColor = contentColor,
        shadowElevation = shadowElevation,
    ) {
        if (useFixed) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(height)
                    .then(dividerModifier)
                    .drawBehind {
                        if (indicatorColor.alpha > 0f) {
                            val range = expressiveFixedPillRange(
                                position = indicatorPositionProvider(),
                                count = tabs.size,
                                innerWidth = size.width,
                                inset = 0f,
                                stretchFactor = 0f,
                            )
                            val indicatorHeight = ClassicDimens.tabIndicatorHeight.toPx()
                            drawRect(
                                color = indicatorColor,
                                topLeft = Offset(range.left, size.height - indicatorHeight),
                                size = Size(range.width, indicatorHeight),
                            )
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEachIndexed { index, label ->
                    val selected = index == safeSelected
                    ClassicTabItem(
                        label = label,
                        selected = selected,
                        contentColor = contentColor,
                        fontSize = fontSize,
                        selectedFontWeight = selectedFontWeight,
                        onClick = { onSelectTab(index) },
                        onLongPressRepeat = if (selected && onSelectedTabLongPressRepeat != null) {
                            { currentLongPress?.invoke() }
                        } else {
                            null
                        },
                        repeatIntervalMs = repeatIntervalMs,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
            }
        } else {
            val scrollState = rememberScrollState()
            val tabBounds = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
            var viewportWidth by remember { mutableIntStateOf(0) }
            LaunchedEffect(tabs.size) { tabBounds.keys.retainAll(tabs.indices.toSet()) }

            if (pagerPositionProvider != null) {
                LaunchedEffect(scrollState, tabs.size) {
                    snapshotFlow { indicatorPositionProvider() }
                        .distinctUntilChanged()
                        .collect { pos ->
                            if (viewportWidth <= 0) return@collect
                            val range = expressiveInterpolatedPillRange(
                                position = pos,
                                bounds = tabBounds,
                                count = tabs.size,
                                stretchFactor = 0f,
                            ) ?: return@collect
                            val target = (range.left + range.width / 2f - viewportWidth / 2f)
                                .roundToInt()
                                .coerceIn(0, scrollState.maxValue)
                            scrollState.scrollTo(target)
                        }
                }
            }
            val selectedBounds = tabBounds[safeSelected]
            LaunchedEffect(safeSelected, selectedBounds, viewportWidth, tabs.size) {
                val (left, width) = selectedBounds ?: return@LaunchedEffect
                if (viewportWidth <= 0) return@LaunchedEffect
                val target = (left + width / 2f - viewportWidth / 2f)
                    .roundToInt()
                    .coerceIn(0, scrollState.maxValue)
                scrollState.animateScrollTo(target)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(height)
                    .then(dividerModifier)
                    .onSizeChanged { viewportWidth = it.width }
                    .horizontalScroll(scrollState)
                    .drawBehind {
                        if (indicatorColor.alpha > 0f) {
                            val range = expressiveInterpolatedPillRange(
                                position = indicatorPositionProvider(),
                                bounds = tabBounds,
                                count = tabs.size,
                                stretchFactor = 0f,
                            ) ?: return@drawBehind
                            val indicatorHeight = ClassicDimens.tabIndicatorHeight.toPx()
                            drawRect(
                                color = indicatorColor,
                                topLeft = Offset(range.left, size.height - indicatorHeight),
                                size = Size(range.width, indicatorHeight),
                            )
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEachIndexed { index, label ->
                    val selected = index == safeSelected
                    ClassicTabItem(
                        label = label,
                        selected = selected,
                        contentColor = contentColor,
                        fontSize = fontSize,
                        selectedFontWeight = selectedFontWeight,
                        onClick = { onSelectTab(index) },
                        onLongPressRepeat = if (selected && onSelectedTabLongPressRepeat != null) {
                            { currentLongPress?.invoke() }
                        } else {
                            null
                        },
                        repeatIntervalMs = repeatIntervalMs,
                        modifier = Modifier
                            .fillMaxHeight()
                            .widthIn(min = minTabWidth)
                            .onGloballyPositioned { coords ->
                                tabBounds[index] = coords.positionInParent().x to coords.size.width.toFloat()
                            },
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpressivePillTrackTabBar(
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
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val pillColor = scheme.primary
    val animatedPositionState = animateFloatAsState(
        targetValue = if (pagerPositionProvider == null) safeSelected.toFloat() else 0f,
        animationSpec = ExpressiveMotion.spatialSpring(),
        label = "expressivePillTrackPos",
    )
    val currentProvider by rememberUpdatedState(pagerPositionProvider)
    val currentCount by rememberUpdatedState(tabs.size)
    val positionProvider: () -> Float = remember(animatedPositionState) {
        {
            val maxIndex = (currentCount - 1).coerceAtLeast(0).toFloat()
            (currentProvider?.invoke() ?: animatedPositionState.value).coerceIn(0f, maxIndex)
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
                .padding(horizontal = 12.dp, vertical = 5.dp)
                .clip(CircleShape)
                .background(scheme.surfaceContainerHigh),
        ) {
            if (useFixed) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(3.dp)
                        .drawBehind {
                            val range = expressiveFixedPillRange(
                                position = positionProvider(),
                                count = tabs.size,
                                innerWidth = size.width,
                                inset = 0f,
                            )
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
                    tabs.forEachIndexed { index, label ->
                        ExpressivePillTrackItem(
                            label = label,
                            index = index,
                            selected = index == safeSelected,
                            positionProvider = positionProvider,
                            fontSize = fontSize,
                            onClick = { onSelectTab(index) },
                            onLongPressRepeat = if (index == safeSelected) onSelectedTabLongPressRepeat else null,
                            repeatIntervalMs = repeatIntervalMs,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                    }
                }
            } else {
                val scrollState = rememberScrollState()
                val tabBounds = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
                var viewportWidth by remember { mutableIntStateOf(0) }
                val insetPx = with(LocalDensity.current) { 3.dp.toPx() }
                LaunchedEffect(tabs.size) { tabBounds.keys.retainAll(tabs.indices.toSet()) }

                if (pagerPositionProvider != null) {
                    LaunchedEffect(scrollState, tabs.size) {
                        snapshotFlow { positionProvider() }
                            .distinctUntilChanged()
                            .collect { pos ->
                                if (viewportWidth <= 0) return@collect
                                val range = expressiveInterpolatedPillRange(
                                    position = pos,
                                    bounds = tabBounds,
                                    count = tabs.size,
                                    stretchFactor = 0f,
                                ) ?: return@collect
                                val target = (insetPx + range.left + range.width / 2f - viewportWidth / 2f)
                                    .roundToInt()
                                    .coerceIn(0, scrollState.maxValue)
                                scrollState.scrollTo(target)
                            }
                    }
                }
                val selectedBounds = tabBounds[safeSelected]
                LaunchedEffect(safeSelected, selectedBounds, viewportWidth, tabs.size) {
                    val (left, width) = selectedBounds ?: return@LaunchedEffect
                    if (viewportWidth <= 0) return@LaunchedEffect
                    val target = (insetPx + left + width / 2f - viewportWidth / 2f)
                        .roundToInt()
                        .coerceIn(0, scrollState.maxValue)
                    scrollState.animateScrollTo(target)
                }

                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .onSizeChanged { viewportWidth = it.width }
                        .horizontalScroll(scrollState)
                        .padding(3.dp)
                        .drawBehind {
                            val range = expressiveInterpolatedPillRange(
                                position = positionProvider(),
                                bounds = tabBounds,
                                count = tabs.size,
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
                    tabs.forEachIndexed { index, label ->
                        ExpressivePillTrackItem(
                            label = label,
                            index = index,
                            selected = index == safeSelected,
                            positionProvider = positionProvider,
                            fontSize = fontSize,
                            onClick = { onSelectTab(index) },
                            onLongPressRepeat = if (index == safeSelected) onSelectedTabLongPressRepeat else null,
                            repeatIntervalMs = repeatIntervalMs,
                            modifier = Modifier
                                .fillMaxHeight()
                                .widthIn(min = 52.dp)
                                .onGloballyPositioned { coords ->
                                    tabBounds[index] = coords.positionInParent().x to coords.size.width.toFloat()
                                },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpressivePillTrackItem(
    label: String,
    index: Int,
    selected: Boolean,
    positionProvider: () -> Float,
    fontSize: TextUnit,
    onClick: () -> Unit,
    onLongPressRepeat: (() -> Unit)?,
    repeatIntervalMs: Long,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val focus by remember(index, positionProvider) {
        derivedStateOf { expressiveTabFocus(positionProvider(), index) }
    }
    val labelColor = lerp(scheme.onSurfaceVariant, scheme.onPrimary, focus)
    val clickModifier = Modifier.longPressRepeatable(
        onClick = onClick,
        onLongPressRepeat = onLongPressRepeat,
        role = Role.Tab,
        repeatIntervalMs = repeatIntervalMs,
        indication = ripple(bounded = true, color = if (selected) scheme.onPrimary else scheme.primary),
    )

    Box(
        modifier = modifier
            .clip(CircleShape)
            .then(clickModifier)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = labelColor,
            fontSize = fontSize,
            fontWeight = if (focus > 0.45f) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Matches legacy `LongPressRepeater`: fires [onLongPressRepeat] immediately once the system
 * long-press timeout elapses, then repeats every [repeatIntervalMs] while held; short taps invoke
 * [onClick].
 */
@Composable
fun Modifier.longPressRepeatable(
    onClick: () -> Unit,
    onLongPressRepeat: (() -> Unit)?,
    role: Role = Role.Button,
    repeatIntervalMs: Long = CLASSIC_LONG_PRESS_REPEAT_MS,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    indication: Indication? = ripple(bounded = true, color = Color.White),
): Modifier {
    if (onLongPressRepeat == null) {
        return clickable(
            interactionSource = interactionSource,
            indication = indication,
            role = role,
            onClick = onClick,
        )
    }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val currentClick by rememberUpdatedState(onClick)
    val currentLongPress by rememberUpdatedState(onLongPressRepeat)
    return this
        .semantics { this.role = role }
        .then(if (indication != null) Modifier.indication(interactionSource, indication) else Modifier)
        .pointerInput(repeatIntervalMs) {
            val longPressTimeoutMs = viewConfiguration.longPressTimeoutMillis
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val press = PressInteraction.Press(down.position)
                interactionSource.tryEmit(press)
                var triggeredLongPress = false
                val repeatJob = scope.launch {
                    delay(longPressTimeoutMs)
                    triggeredLongPress = true
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    while (true) {
                        currentLongPress.invoke()
                        delay(repeatIntervalMs)
                    }
                }
                val up = waitForUpOrCancellation()
                repeatJob.cancel()
                if (up != null) {
                    interactionSource.tryEmit(PressInteraction.Release(press))
                    if (!triggeredLongPress) currentClick()
                } else {
                    interactionSource.tryEmit(PressInteraction.Cancel(press))
                }
            }
        }
}

@Composable
private fun ClassicTabItem(
    label: String,
    selected: Boolean,
    contentColor: Color,
    fontSize: TextUnit,
    selectedFontWeight: FontWeight,
    onClick: () -> Unit,
    onLongPressRepeat: (() -> Unit)?,
    repeatIntervalMs: Long,
    modifier: Modifier = Modifier,
) {
    val clickModifier = Modifier.longPressRepeatable(
        onClick = onClick,
        onLongPressRepeat = onLongPressRepeat,
        role = Role.Tab,
        repeatIntervalMs = repeatIntervalMs,
    )

    Box(
        modifier = modifier
            .then(clickModifier)
            .padding(horizontal = ClassicDimens.spaceMD),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) contentColor else contentColor.copy(alpha = 0.74f),
            fontSize = fontSize,
            fontWeight = if (selected) selectedFontWeight else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun ClassicDivider(
    modifier: Modifier = Modifier,
    horizontalInset: Dp = 0.dp,
    thickness: Dp = ClassicDimens.dividerThickness,
    color: Color = LocalClassicColors.current.divider,
) {
    HorizontalDivider(
        modifier = modifier.padding(horizontal = horizontalInset),
        thickness = thickness,
        color = color,
    )
}

/**
 * Compact AppCompat SwitchCompat visual equivalent (32x14dp track + 20dp circular elevated thumb).
 */
@Composable
fun ClassicSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    if (isExpressiveComposition) {
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            enabled = enabled,
            thumbContent = if (checked) {
                {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        modifier = Modifier.size(SwitchDefaults.IconSize),
                    )
                }
            } else {
                null
            },
        )
        return
    }

    val colors = LocalClassicColors.current
    val thumbColor = when {
        !enabled -> colors.textDisabled
        checked -> colors.accent
        colors.isDark -> Color(0xFFBDBDBD)
        else -> Color(0xFFFAFAFA)
    }
    val trackColor = when {
        !enabled -> colors.textDisabled.copy(alpha = 0.3f)
        checked -> colors.accent.copy(alpha = 0.45f)
        colors.isDark -> Color(0x4DFFFFFF)
        else -> Color(0x42000000)
    }
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 14.dp else 0.dp,
        label = "classicSwitchThumb",
    )

    Box(
        modifier = modifier
            .width(34.dp)
            .height(24.dp)
            .then(
                if (onCheckedChange != null) {
                    Modifier.toggleable(
                        value = checked,
                        enabled = enabled,
                        role = Role.Switch,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onValueChange = onCheckedChange,
                    )
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 1.dp)
                .height(14.dp)
                .clip(CircleShape)
                .background(trackColor),
        )
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(20.dp)
                .shadow(elevation = 2.dp, shape = CircleShape)
                .clip(CircleShape)
                .background(thumbColor),
        )
    }
}

/**
 * Material 2 SeekBar visual equivalent (2dp thin track + 16dp circular thumb).
 */
@Composable
fun ClassicSeekBar(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    if (isExpressiveComposition) {
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            onValueChangeFinished = onValueChangeFinished,
            modifier = modifier.fillMaxWidth(),
        )
        return
    }

    val colors = LocalClassicColors.current
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-4f)
    val clampedFraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    val currentOnChange by rememberUpdatedState(onValueChange)
    val currentOnFinish by rememberUpdatedState(onValueChangeFinished)
    var trackWidthPx by remember { mutableFloatStateOf(1f) }
    var isDragging by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val baseThumbRadiusPx = with(density) { 8.dp.toPx() }
    val activeThumbRadiusPx = with(density) { (if (isDragging) 10.dp else 8.dp).toPx() }

    fun updateFromX(x: Float) {
        val usable = (trackWidthPx - baseThumbRadiusPx * 2).coerceAtLeast(1f)
        val fraction = ((x - baseThumbRadiusPx) / usable).coerceIn(0f, 1f)
        currentOnChange(valueRange.start + fraction * span)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(valueRange) {
                detectTapGestures { offset ->
                    updateFromX(offset.x)
                    currentOnFinish?.invoke()
                }
            }
            .pointerInput(valueRange) {
                detectHorizontalDragGestures(
                    onDragStart = { isDragging = true },
                    onDragEnd = {
                        isDragging = false
                        currentOnFinish?.invoke()
                    },
                    onDragCancel = {
                        isDragging = false
                        currentOnFinish?.invoke()
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        updateFromX(change.position.x)
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val centerY = size.height / 2f
            val startX = baseThumbRadiusPx
            val endX = (size.width - baseThumbRadiusPx).coerceAtLeast(startX)
            val thumbX = startX + clampedFraction * (endX - startX)
            val stroke = 3.dp.toPx()

            drawLine(
                color = colors.textDisabled,
                start = Offset(startX, centerY),
                end = Offset(endX, centerY),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = colors.textPrimary,
                start = Offset(startX, centerY),
                end = Offset(thumbX, centerY),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
            drawCircle(
                color = colors.accent,
                radius = activeThumbRadiusPx,
                center = Offset(thumbX, centerY),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClassicPullRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    indicatorTopPadding: Dp = 0.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LocalClassicColors.current
    val expressive = isExpressiveComposition
    val state = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        state = state,
        modifier = modifier,
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = state,
                isRefreshing = isRefreshing,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = indicatorTopPadding),
                containerColor = when {
                    expressive -> MaterialTheme.colorScheme.surfaceContainerHigh
                    colors.isDark -> Color(0xFF424242)
                    else -> Color.White
                },
                color = if (expressive) MaterialTheme.colorScheme.primary else colors.accent,
            )
        },
        content = content,
    )
}

@Composable
fun ClassicLoadingView(
    modifier: Modifier = Modifier,
    tipText: String? = null,
) {
    val colors = LocalClassicColors.current
    val expressive = isExpressiveComposition
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = ClassicDimens.spaceXXL),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (expressive) {
            CircularProgressIndicator(
                modifier = Modifier.size(ClassicDimens.touchTargetSize),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                strokeWidth = 4.dp,
                strokeCap = StrokeCap.Round,
            )
        } else {
            CircularProgressIndicator(
                modifier = Modifier.size(ClassicDimens.touchTargetSize),
                color = colors.accent,
                strokeWidth = ClassicDimens.spaceXS,
            )
        }
        if (!tipText.isNullOrBlank()) {
            Text(
                text = tipText,
                color = colors.textPrimary,
                style = if (expressive) MaterialTheme.typography.bodyLarge else ClassicTextStyles.itemTitle,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = ClassicDimens.spaceLG),
            )
        }
    }
}

@Composable
fun ClassicEmptyView(
    text: String,
    modifier: Modifier = Modifier,
) {
    val colors = LocalClassicColors.current
    val expressive = isExpressiveComposition
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(ClassicDimens.spaceXXL),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = colors.textSecondary,
            style = if (expressive) MaterialTheme.typography.bodyLarge else ClassicTextStyles.body,
        )
    }
}

@Composable
fun ClassicErrorView(
    text: String,
    retryText: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalClassicColors.current
    val expressive = isExpressiveComposition
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(ClassicDimens.spaceXXL),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = text,
            color = colors.textPrimary,
            style = if (expressive) MaterialTheme.typography.bodyLarge else ClassicTextStyles.body,
            textAlign = TextAlign.Center,
        )
        Box(
            modifier = Modifier
                .padding(top = if (expressive) 16.dp else ClassicDimens.spaceSM)
                .then(
                    if (expressive) {
                        Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer)
                    } else {
                        Modifier
                    },
                )
                .clickable(role = Role.Button, onClick = onRetry)
                .padding(
                    horizontal = if (expressive) 24.dp else ClassicDimens.spaceLG,
                    vertical = if (expressive) 12.dp else 10.dp,
                ),
        ) {
            Text(
                text = retryText,
                color = if (expressive) MaterialTheme.colorScheme.onPrimaryContainer else colors.accent,
                style = if (expressive) MaterialTheme.typography.labelLarge else ClassicTextStyles.button,
            )
        }
    }
}
