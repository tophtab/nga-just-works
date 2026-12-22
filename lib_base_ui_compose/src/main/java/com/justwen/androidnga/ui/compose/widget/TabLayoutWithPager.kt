package com.justwen.androidnga.ui.compose.widget

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.justwen.androidnga.ui.compose.classic.ClassicDimens
import com.justwen.androidnga.ui.compose.classic.ClassicTextStyles
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.expressive.ExpressiveMotion
import com.justwen.androidnga.ui.compose.expressive.ExpressiveShapes
import com.justwen.androidnga.ui.compose.expressive.isExpressiveComposition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val TabEdgeMoveDelayMillis = 120L

data class PagerInteractionState(val settledPage: Int, val isScrollInProgress: Boolean)

internal data class StableTabMove(val fromIndex: Int, val toIndex: Int, val order: List<String>)

internal fun resolveStableTabMove(order: List<String>, draggedKey: String, targetIndex: Int): StableTabMove? {
    val fromIndex = order.indexOf(draggedKey)
    if (fromIndex !in order.indices || targetIndex !in order.indices || fromIndex == targetIndex) return null
    val movedOrder = order.toMutableList().apply { add(targetIndex, removeAt(fromIndex)) }
    return StableTabMove(fromIndex, targetIndex, movedOrder)
}

internal fun resolveRenderedTabTargetIndex(
    renderedOrder: List<String>,
    tabBounds: Map<String, Rect>,
    reorderableRange: IntRange,
    pointerX: Float,
    visibleBounds: Rect? = null,
): Int? {
    val first = reorderableRange.first.coerceAtLeast(0)
    val last = reorderableRange.last.coerceAtMost(renderedOrder.lastIndex)
    if (first > last) return null
    return (first..last).firstOrNull { candidateIndex ->
        val bounds = tabBounds[renderedOrder[candidateIndex]] ?: return@firstOrNull false
        val visible = visibleBounds == null || (bounds.right >= visibleBounds.left && bounds.left <= visibleBounds.right)
        visible && pointerX in bounds.left..bounds.right
    }
}

@Suppress("ModifierParameter")
@Preview
@Composable
fun TabLayoutWithPager(
    tabs: List<String> = arrayListOf("1", "2"),
    initialPage: Int = 0,
    fixed: Boolean = false,
    userScrollEnabled: Boolean = true,
    pagerModifier: Modifier = Modifier,
    onPagerInteractionChanged: ((PagerInteractionState?) -> Unit)? = null,
    tabKeys: List<String> = tabs,
    reorderableTabRange: IntRange? = null,
    onTabReorderStart: ((tabKey: String) -> Unit)? = null,
    onTabReorderMove: ((fromIndex: Int, toIndex: Int) -> Boolean)? = null,
    onTabReorderCommit: (() -> Unit)? = null,
    onTabReorderCancel: (() -> Unit)? = null,
    onTabReorderActiveChanged: (Boolean) -> Unit = {},
    overlayTabs: Boolean = false,
    tabsTopPadding: Dp = 0.dp,
    overlayPageContent: (@Composable (index: Int, headerHeight: Dp) -> Unit)? = null,
    content: @Composable ((index: Int) -> Unit)? = null,
) {
    val pagerState = rememberPagerState(pageCount = { tabs.size }, initialPage = initialPage)
    val miuixTabs = rememberMiuixTabColors()
    val coroutineScope = rememberCoroutineScope()
    val hapticFeedback = LocalHapticFeedback.current
    val edgeThreshold = with(LocalDensity.current) { 56.dp.toPx() }
    val stableKeysAreValid = tabKeys.size == tabs.size && tabKeys.distinct().size == tabs.size
    val effectiveTabKeys = if (stableKeysAreValid) tabKeys else tabs.indices.map { "tab-$it" }
    val reorderConfigured = stableKeysAreValid && reorderableTabRange != null &&
        onTabReorderStart != null && onTabReorderMove != null && onTabReorderCommit != null && onTabReorderCancel != null

    val currentOnPagerInteractionChanged by rememberUpdatedState(onPagerInteractionChanged)
    val currentTabKeys by rememberUpdatedState(effectiveTabKeys)
    val currentReorderableTabRange by rememberUpdatedState(reorderableTabRange)
    val currentOnTabReorderStart by rememberUpdatedState(onTabReorderStart)
    val currentOnTabReorderMove by rememberUpdatedState(onTabReorderMove)
    val currentOnTabReorderCommit by rememberUpdatedState(onTabReorderCommit)
    val currentOnTabReorderCancel by rememberUpdatedState(onTabReorderCancel)
    val currentOnTabReorderActiveChanged by rememberUpdatedState(onTabReorderActiveChanged)

    val tabBounds = remember { mutableStateMapOf<String, Rect>() }
    var tabRowBounds by remember { mutableStateOf<Rect?>(null) }
    var draggedTabKey by remember { mutableStateOf<String?>(null) }
    var draggedTabOrder by remember { mutableStateOf<List<String>?>(null) }
    var draggedPointerX by remember { mutableFloatStateOf(0f) }
    var draggedTouchOffsetX by remember { mutableFloatStateOf(0f) }
    var edgeMoveDirection by remember { mutableIntStateOf(0) }
    var selectedTabKey by remember { mutableStateOf(effectiveTabKeys.getOrNull(initialPage)) }

    fun allowedRange(keys: List<String>): IntRange? {
        val configured = currentReorderableTabRange ?: return null
        val first = configured.first.coerceAtLeast(0)
        val last = configured.last.coerceAtMost(keys.lastIndex)
        return if (first <= last) first..last else null
    }

    fun moveDraggedTabTo(targetIndex: Int): Boolean {
        val draggedKey = draggedTabKey ?: return false
        val keys = draggedTabOrder ?: currentTabKeys
        val range = allowedRange(keys) ?: return false
        val move = resolveStableTabMove(keys, draggedKey, targetIndex) ?: return false
        if (move.fromIndex !in range || move.toIndex !in range) return false
        if (currentOnTabReorderMove?.invoke(move.fromIndex, move.toIndex) != true) return false
        draggedTabOrder = move.order
        return true
    }

    fun moveDraggedTabBy(direction: Int): Boolean {
        val draggedKey = draggedTabKey ?: return false
        val keys = draggedTabOrder ?: currentTabKeys
        val range = allowedRange(keys) ?: return false
        val fromIndex = keys.indexOf(draggedKey)
        if (fromIndex !in range) return false
        return moveDraggedTabTo((fromIndex + direction).coerceIn(range))
    }

    fun finishTabReorder(commit: Boolean) {
        if (draggedTabKey == null) return
        if (commit) currentOnTabReorderCommit?.invoke() else currentOnTabReorderCancel?.invoke()
        draggedTabKey = null; draggedTabOrder = null; draggedPointerX = 0f; draggedTouchOffsetX = 0f; edgeMoveDirection = 0
        currentOnTabReorderActiveChanged(false)
    }

    fun moveTabForAccessibility(tabKey: String, targetIndex: (Int, IntRange) -> Int): Boolean {
        val keys = currentTabKeys
        val range = allowedRange(keys) ?: return false
        val fromIndex = keys.indexOf(tabKey)
        if (fromIndex !in range) return false
        val toIndex = targetIndex(fromIndex, range)
        if (toIndex !in range || toIndex == fromIndex) return false
        currentOnTabReorderStart?.invoke(tabKey)
        currentOnTabReorderActiveChanged(true)
        val moved = currentOnTabReorderMove?.invoke(fromIndex, toIndex) == true
        if (moved) currentOnTabReorderCommit?.invoke() else currentOnTabReorderCancel?.invoke()
        currentOnTabReorderActiveChanged(false)
        return moved
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { PagerInteractionState(pagerState.settledPage, pagerState.isScrollInProgress) }
            .collect { currentOnPagerInteractionChanged?.invoke(it) }
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect { page ->
            if (draggedTabKey == null) currentTabKeys.getOrNull(page)?.let { selectedTabKey = it }
        }
    }
    LaunchedEffect(effectiveTabKeys) {
        val selectedIndex = effectiveTabKeys.indexOf(selectedTabKey)
        if (selectedIndex >= 0 && selectedIndex != pagerState.currentPage) pagerState.scrollToPage(selectedIndex)
    }
    LaunchedEffect(draggedTabKey, edgeMoveDirection) {
        while (draggedTabKey != null && edgeMoveDirection != 0) {
            delay(TabEdgeMoveDelayMillis)
            if (!moveDraggedTabBy(edgeMoveDirection)) edgeMoveDirection = 0
        }
    }
    DisposableEffect(pagerState) {
        onDispose {
            if (draggedTabKey != null) { currentOnTabReorderCancel?.invoke(); currentOnTabReorderActiveChanged(false) }
            currentOnPagerInteractionChanged?.invoke(null)
        }
    }

    val logicalSelectedIndex = effectiveTabKeys.indexOf(selectedTabKey).takeIf { it >= 0 } ?: pagerState.currentPage
    val rowSelectedIndex = draggedTabKey?.let(effectiveTabKeys::indexOf)?.takeIf { it >= 0 } ?: logicalSelectedIndex
    val tabRowItems: @Composable () -> Unit = {
        tabs.forEachIndexed { index, title ->
            val stableKey = effectiveTabKeys[index]
            key(stableKey) {
                DisposableEffect(stableKey) { onDispose { tabBounds.remove(stableKey) } }
                val range = allowedRange(effectiveTabKeys)
                val isReorderable = reorderConfigured && range != null && index in range
                val isDragging = draggedTabKey == stableKey
                val accessibilityActions = if (isReorderable) listOf(
                    CustomAccessibilityAction("左移") { moveTabForAccessibility(stableKey) { f, r -> r.first.coerceAtLeast(f - 1) } },
                    CustomAccessibilityAction("右移") { moveTabForAccessibility(stableKey) { f, r -> r.last.coerceAtMost(f + 1) } },
                    CustomAccessibilityAction("移到最前") { moveTabForAccessibility(stableKey) { _, r -> r.first } },
                    CustomAccessibilityAction("移到最后") { moveTabForAccessibility(stableKey) { _, r -> r.last } },
                ) else emptyList()
                val reorderModifier = if (isReorderable) Modifier.pointerInput(stableKey, reorderableTabRange) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { touchOffset ->
                            draggedTabOrder = currentTabKeys.toList()
                            currentOnTabReorderStart?.invoke(stableKey)
                            draggedTabKey = stableKey
                            draggedTouchOffsetX = touchOffset.x
                            draggedPointerX = (tabBounds[stableKey]?.left ?: 0f) + touchOffset.x
                            edgeMoveDirection = 0
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                            currentOnTabReorderActiveChanged(true)
                        },
                        onDragCancel = { finishTabReorder(commit = false) },
                        onDragEnd = { finishTabReorder(commit = true) },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            draggedPointerX += dragAmount.x
                            val rowBounds = tabRowBounds
                            val newEdgeDirection = when {
                                rowBounds == null -> 0
                                draggedPointerX <= rowBounds.left + edgeThreshold -> -1
                                draggedPointerX >= rowBounds.right - edgeThreshold -> 1
                                else -> 0
                            }
                            if (newEdgeDirection != 0 && newEdgeDirection != edgeMoveDirection) moveDraggedTabBy(newEdgeDirection)
                            edgeMoveDirection = newEdgeDirection
                            if (newEdgeDirection == 0) {
                                allowedRange(draggedTabOrder ?: currentTabKeys)?.let { r ->
                                    resolveRenderedTabTargetIndex(currentTabKeys, tabBounds, r, draggedPointerX, rowBounds)
                                }?.let(::moveDraggedTabTo)
                            }
                        },
                    )
                } else Modifier

                val tabModifier = Modifier
                    .onGloballyPositioned { tabBounds[stableKey] = it.boundsInRoot() }
                    .zIndex(if (isDragging) 1f else 0f)
                    .graphicsLayer {
                        if (isDragging) {
                            translationX = draggedPointerX - (tabBounds[stableKey]?.left ?: 0f) - draggedTouchOffsetX
                            shadowElevation = 8.dp.toPx()
                        }
                    }
                    .semantics { customActions = accessibilityActions }
                    .then(reorderModifier)
                val onTabClick: () -> Unit = { coroutineScope.launch { pagerState.animateScrollToPage(index) } }
                if (miuixTabs != null) {
                    MiuixTab(title, logicalSelectedIndex == index, isDragging, miuixTabs, onTabClick, tabModifier, index)
                } else if (isExpressiveComposition) {
                    val selected = logicalSelectedIndex == index
                    val scheme = MaterialTheme.colorScheme
                    val (targetStart, targetEnd) = ExpressiveShapes.connectedHorizontalRadii(
                        index = index,
                        count = tabs.size,
                        selected = selected,
                        outer = 20.dp,
                        inner = 8.dp,
                    )
                    val startRadius by animateDpAsState(
                        targetValue = targetStart,
                        animationSpec = ExpressiveMotion.spatialSpring(),
                        label = "expressiveHomeTabStart",
                    )
                    val endRadius by animateDpAsState(
                        targetValue = targetEnd,
                        animationSpec = ExpressiveMotion.spatialSpring(),
                        label = "expressiveHomeTabEnd",
                    )
                    val chipBg by animateColorAsState(
                        targetValue = if (selected) scheme.primary else scheme.surfaceContainerHigh,
                        animationSpec = ExpressiveMotion.effectsSpring(),
                        label = "expressiveHomeTabBg",
                    )
                    val chipText by animateColorAsState(
                        targetValue = if (selected) scheme.onPrimary else scheme.onSurfaceVariant,
                        animationSpec = ExpressiveMotion.effectsSpring(),
                        label = "expressiveHomeTabText",
                    )
                    val chipShape = RoundedCornerShape(
                        topStart = startRadius,
                        bottomStart = startRadius,
                        topEnd = endRadius,
                        bottomEnd = endRadius,
                    )
                    Box(
                        modifier = tabModifier
                            .height(48.dp)
                            .padding(horizontal = 2.dp, vertical = 5.dp)
                            .clip(chipShape)
                            .background(chipBg)
                            .clickable(role = Role.Tab, onClick = onTabClick)
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = title,
                            color = chipText,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    Tab(
                        selected = logicalSelectedIndex == index,
                        selectedContentColor = LocalContentColor.current,
                        unselectedContentColor = LocalContentColor.current.copy(alpha = 0.74f),
                        onClick = onTabClick,
                        modifier = if (fixed) tabModifier else tabModifier.widthIn(min = 92.dp),
                        text = {
                            Text(
                                text = title,
                                style = if (fixed) ClassicTextStyles.button else ClassicTextStyles.button.copy(letterSpacing = 1.0.sp),
                                maxLines = if (fixed) 2 else 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                        },
                    )
                }
            }
        }
    }

    val tabsHeader: @Composable () -> Unit = {
        val rowModifier = Modifier.onGloballyPositioned { tabRowBounds = it.boundsInRoot() }
        val classicColors = LocalClassicColors.current
        val expressive = isExpressiveComposition
        val containerColor = classicColors.toolbarBackground
        val tabContentColor = if (expressive) MaterialTheme.colorScheme.primary else Color.White
        val classicTabDivider: @Composable () -> Unit = {
            if (!expressive) {
                HorizontalDivider(
                    thickness = ClassicDimens.dividerThickness,
                    color = Color.White.copy(alpha = 0.12f),
                )
            }
        }
        when {
            miuixTabs != null -> MiuixReorderableTabRow(rowSelectedIndex, miuixTabs, rowModifier) { tabRowItems() }
            fixed -> PrimaryTabRow(
                selectedTabIndex = logicalSelectedIndex, modifier = rowModifier,
                containerColor = containerColor, contentColor = tabContentColor,
                indicator = {
                    if (!expressive && logicalSelectedIndex in tabs.indices) {
                        TabRowDefaults.SecondaryIndicator(
                            Modifier.tabIndicatorOffset(logicalSelectedIndex, matchContentSize = false),
                            height = ClassicDimens.tabIndicatorHeight,
                            color = Color.White,
                        )
                    }
                },
                divider = classicTabDivider,
                tabs = tabRowItems,
            )
            else -> PrimaryScrollableTabRow(
                selectedTabIndex = rowSelectedIndex, modifier = rowModifier,
                containerColor = containerColor, contentColor = tabContentColor,
                edgePadding = if (expressive) 12.dp else 0.dp,
                indicator = {
                    if (!expressive && logicalSelectedIndex in tabs.indices) {
                        TabRowDefaults.SecondaryIndicator(
                            Modifier.tabIndicatorOffset(logicalSelectedIndex, matchContentSize = false),
                            height = ClassicDimens.tabIndicatorHeight,
                            color = Color.White,
                        )
                    }
                },
                divider = classicTabDivider,
                tabs = tabRowItems,
            )
        }
    }
    val pagerContent: @Composable (Dp) -> Unit = { headerHeight ->
        HorizontalPager(
            state = pagerState, modifier = pagerModifier, userScrollEnabled = userScrollEnabled && draggedTabKey == null,
            key = { currentTabKeys.getOrNull(it) ?: "__pending_tab_$it" },
        ) { pageIndex ->
            if (overlayTabs && overlayPageContent != null) overlayPageContent(pageIndex, headerHeight)
            else content?.invoke(pageIndex)
        }
    }
    if (overlayTabs) {
        SubcomposeLayout(Modifier.fillMaxSize()) { constraints ->
            val header = subcompose("tabs") { Box(Modifier.padding(top = tabsTopPadding)) { tabsHeader() } }
                .map { it.measure(constraints.copy(minHeight = 0)) }
            val headerHeight = (header.maxOfOrNull { it.height } ?: 0).toDp()
            val pages = subcompose("pages") { pagerContent(headerHeight) }.map { it.measure(constraints) }
            layout(constraints.maxWidth, constraints.maxHeight) {
                pages.forEach { it.placeRelative(0, 0) }
                header.forEach { it.placeRelative(0, 0) }
            }
        }
    } else {
        Column { tabsHeader(); pagerContent(0.dp) }
    }
}
