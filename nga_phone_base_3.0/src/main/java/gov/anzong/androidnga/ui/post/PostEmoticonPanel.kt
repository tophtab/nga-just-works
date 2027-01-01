package gov.anzong.androidnga.ui.post

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import com.justwen.androidnga.ui.compose.classic.ClassicDimens
import com.justwen.androidnga.ui.compose.classic.ClassicTextStyles
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import gov.anzong.androidnga.common.util.EmoticonOrderResolver
import gov.anzong.androidnga.common.util.EmoticonOrderStore
import gov.anzong.androidnga.common.util.EmoticonUtils
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val EMOTICON_COLUMNS = 4

@Immutable
private data class EmoticonEntry(
    val rawIndex: Int,
    val code: String,
    val name: String,
    val assetUri: String,
    val needsLightBackdropInDark: Boolean,
)

private class EmoticonGroup(
    val groupIndex: Int,
    key: String,
    val label: String,
) {
    // Construct each page on demand and retain its order only for this panel's lifetime.
    val entries by lazy(LazyThreadSafetyMode.NONE) {
        val rawGroup = EmoticonUtils.EMOTICON_URL[groupIndex]
        val needsLightBackdrop = key == "ac" || key == "a2" || key == "dt"
        loadOrderSafely(groupIndex, rawGroup.size).map { rawIndex ->
            val (name, fileName) = rawGroup[rawIndex]
            EmoticonEntry(
                rawIndex = rawIndex,
                code = "[s:$key:$name]",
                name = name,
                assetUri = "file:///android_asset/$key/${fileName.substringAfterLast('/')}",
                needsLightBackdropInDark = needsLightBackdrop,
            )
        }.toMutableStateList()
    }
}

@Composable
fun PostEmoticonPanel(
    isMiuixStyle: Boolean,
    onInsertEmoticon: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val groups = remember {
        EmoticonUtils.EMOTICON_LABEL.mapIndexed { index, (key, label) -> EmoticonGroup(index, key, label) }
    }
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = 0) { groups.size }
    val tabScrollState = rememberScrollState()

    val tabRequests = remember(groups) { groups.map { BringIntoViewRequester() } }
    // Only reveal the clipped part of the actual tab, after the swipe settles.
    LaunchedEffect(pagerState.settledPage, tabScrollState.viewportSize, tabScrollState.maxValue) {
        if (tabScrollState.viewportSize > 0 && tabScrollState.maxValue > 0) {
            tabRequests.getOrNull(pagerState.settledPage)?.bringIntoView()
        }
    }

    val panelBg: Color
    val isDark: Boolean
    val dividerColor: Color
    if (isMiuixStyle) {
        panelBg = MiuixTheme.colorScheme.surface
        isDark = panelBg.luminance() < 0.5f
        dividerColor = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.16f)
    } else {
        val c = LocalClassicColors.current
        panelBg = c.windowBackground
        isDark = c.isDark
        dividerColor = c.divider
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(panelBg),
    ) {
        if (isMiuixStyle) HorizontalDivider(thickness = 0.5.dp, color = dividerColor)

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) { pageIndex ->
            val group = groups[pageIndex]
            ReorderableEmoticonGrid(
                groupIndex = group.groupIndex,
                entries = group.entries,
                isMiuix = isMiuixStyle,
                isDark = isDark,
                onInsertEmoticon = onInsertEmoticon,
            )
        }

        if (isMiuixStyle) {
            val scheme = MiuixTheme.colorScheme
            val trackBg = lerp(scheme.surface, scheme.onSurface, 0.04f)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, top = 4.dp, end = 12.dp, bottom = 6.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(trackBg)
                    .selectableGroup()
                    .horizontalScroll(tabScrollState)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                groups.forEachIndexed { index, group ->
                    val isSelected = index == pagerState.currentPage
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSelected) scheme.surfaceContainer else Color.Transparent)
                            .bringIntoViewRequester(tabRequests[index])
                            .selectable(selected = isSelected, role = Role.Tab) {
                                scope.launch { pagerState.animateScrollToPage(index) }
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = group.label,
                            color = if (isSelected) scheme.onSurface else scheme.onSurfaceVariantSummary,
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        } else {
            val classic = LocalClassicColors.current
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp)
                    .background(classic.windowBackground)
                    .selectableGroup()
                    .horizontalScroll(tabScrollState),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                groups.forEachIndexed { index, group ->
                    val isSelected = index == pagerState.currentPage
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .widthIn(min = 72.dp)
                            .drawBehind {
                                if (isSelected) {
                                    val h = ClassicDimens.tabIndicatorHeight.toPx()
                                    drawRect(
                                        color = classic.accent,
                                        topLeft = Offset(0f, size.height - h),
                                        size = Size(size.width, h),
                                    )
                                }
                            }
                            .bringIntoViewRequester(tabRequests[index])
                            .selectable(selected = isSelected, role = Role.Tab) {
                                scope.launch { pagerState.animateScrollToPage(index) }
                            }
                            .padding(horizontal = ClassicDimens.spaceMD),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = group.label,
                            color = if (isSelected) classic.accent else classic.textSecondary,
                            style = if (isSelected) ClassicTextStyles.sectionHeader else ClassicTextStyles.subtitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReorderableEmoticonGrid(
    groupIndex: Int,
    entries: MutableList<EmoticonEntry>,
    isMiuix: Boolean,
    isDark: Boolean,
    onInsertEmoticon: (String) -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val gridState = rememberLazyGridState()
    var draggingIndex by remember(groupIndex) { mutableStateOf<Int?>(null) }
    var dragOffset by remember(groupIndex) { mutableStateOf(Offset.Zero) }
    var dragPointerY by remember(groupIndex) { mutableFloatStateOf(0f) }
    var preDragSnapshot by remember(groupIndex) { mutableStateOf<List<EmoticonEntry>?>(null) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val viewportHeightPx = with(density) { maxHeight.toPx() }
        val edgeZonePx = with(density) { 48.dp.toPx() }
        val scrollStepPx = with(density) { 10.dp.toPx() }

        LaunchedEffect(draggingIndex != null, viewportHeightPx) {
            if (draggingIndex == null) return@LaunchedEffect
            while (draggingIndex != null) {
                val speed = when {
                    dragPointerY < edgeZonePx -> -scrollStepPx * ((edgeZonePx - dragPointerY) / edgeZonePx).coerceIn(0.25f, 1.5f)
                    dragPointerY > viewportHeightPx - edgeZonePx ->
                        scrollStepPx * ((dragPointerY - (viewportHeightPx - edgeZonePx)) / edgeZonePx).coerceIn(0.25f, 1.5f)
                    else -> 0f
                }
                if (speed != 0f) {
                    val scrolled = gridState.scrollBy(speed)
                    if (scrolled != 0f) {
                        val currentIdx = draggingIndex
                        val currentItem = currentIdx?.let { idx ->
                            gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == idx }
                        }
                        if (currentIdx != null && currentItem != null) {
                            val centerX = currentItem.offset.x + currentItem.size.width / 2f + dragOffset.x
                            val centerY = currentItem.offset.y + currentItem.size.height / 2f + dragOffset.y
                            val target = gridState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                                item.index != currentIdx &&
                                    centerX >= item.offset.x &&
                                    centerX <= item.offset.x + item.size.width &&
                                    centerY >= item.offset.y &&
                                    centerY <= item.offset.y + item.size.height
                            }
                            if (target != null && target.index in entries.indices) {
                                val moved = entries.removeAt(currentIdx)
                                entries.add(target.index, moved)
                                dragOffset = Offset(
                                    x = dragOffset.x + (currentItem.offset.x - target.offset.x),
                                    y = dragOffset.y + (currentItem.offset.y - target.offset.y),
                                )
                                draggingIndex = target.index
                            }
                        }
                    }
                }
                delay(16L)
            }
        }

        val cellHeight = resolveEmoticonCellHeight(maxHeight)
        // Keep the old 3× inset, but leave 40 dp for the image plus the dark backdrop in narrow cells.
        val shortSide = minOf(maxWidth / EMOTICON_COLUMNS, cellHeight)
        val cellPadding = ((shortSide - 44.dp) / 2).coerceIn(0.dp, 10.5.dp)

        LazyVerticalGrid(
            columns = GridCells.Fixed(EMOTICON_COLUMNS),
            state = gridState,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(groupIndex) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { startOffset ->
                            val hit = gridState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                                startOffset.x >= item.offset.x &&
                                    startOffset.x <= item.offset.x + item.size.width &&
                                    startOffset.y >= item.offset.y &&
                                    startOffset.y <= item.offset.y + item.size.height
                            }
                            if (hit != null && hit.index in entries.indices) {
                                preDragSnapshot = entries.toList()
                                draggingIndex = hit.index
                                dragOffset = Offset.Zero
                                dragPointerY = startOffset.y
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                        },
                        onDrag = { change, amount ->
                            val currentIdx = draggingIndex ?: return@detectDragGesturesAfterLongPress
                            change.consume()
                            dragOffset += amount
                            dragPointerY = change.position.y
                            val currentItem = gridState.layoutInfo.visibleItemsInfo
                                .firstOrNull { it.index == currentIdx } ?: return@detectDragGesturesAfterLongPress
                            val centerX = currentItem.offset.x + currentItem.size.width / 2f + dragOffset.x
                            val centerY = currentItem.offset.y + currentItem.size.height / 2f + dragOffset.y
                            val target = gridState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                                item.index != currentIdx &&
                                    centerX >= item.offset.x &&
                                    centerX <= item.offset.x + item.size.width &&
                                    centerY >= item.offset.y &&
                                    centerY <= item.offset.y + item.size.height
                            }
                            if (target != null && target.index in entries.indices) {
                                val moved = entries.removeAt(currentIdx)
                                entries.add(target.index, moved)
                                dragOffset = Offset(
                                    x = dragOffset.x + (currentItem.offset.x - target.offset.x),
                                    y = dragOffset.y + (currentItem.offset.y - target.offset.y),
                                )
                                draggingIndex = target.index
                            }
                        },
                        onDragEnd = {
                            if (draggingIndex != null) {
                                persistEmoticonOrder(groupIndex, entries)
                            }
                            preDragSnapshot = null
                            draggingIndex = null
                            dragOffset = Offset.Zero
                        },
                        onDragCancel = {
                            preDragSnapshot?.let { snapshot ->
                                entries.clear()
                                entries.addAll(snapshot)
                            }
                            preDragSnapshot = null
                            draggingIndex = null
                            dragOffset = Offset.Zero
                        },
                    )
                },
            contentPadding = PaddingValues(0.dp),
        ) {
            itemsIndexed(
                items = entries,
                key = { _, item -> item.code },
            ) { index, entry ->
                val isDragging = draggingIndex == index
                val cellBg = if (isDark && entry.needsLightBackdropInDark) {
                    Color.White.copy(alpha = if (isMiuix) 0.92f else 1f)
                } else {
                    Color.Transparent
                }
                val cellModifier = Modifier
                    .fillMaxWidth()
                    .height(cellHeight)
                    .zIndex(if (isDragging) 1f else 0f)
                    .graphicsLayer {
                        if (isDragging) {
                            translationX = dragOffset.x
                            translationY = dragOffset.y
                            scaleX = 1.12f
                            scaleY = 1.12f
                            alpha = 0.9f
                        }
                    }
                    .then(if (isMiuix) Modifier.clip(RoundedCornerShape(10.dp)) else Modifier)
                    .clickable(enabled = draggingIndex == null) { onInsertEmoticon(entry.code) }
                    .padding(cellPadding)

                Box(modifier = cellModifier, contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(if (isMiuix) Modifier.clip(RoundedCornerShape(8.dp)) else Modifier)
                            .background(cellBg)
                            .padding(if (cellBg != Color.Transparent) 2.dp else 0.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        AsyncImage(
                            model = remember(entry.assetUri, context) {
                                ImageRequest.Builder(context)
                                    .data(entry.assetUri)
                                    .crossfade(false)
                                    .build()
                            },
                            contentDescription = entry.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }
}

internal fun resolveEmoticonCellHeight(viewportHeight: Dp): Dp =
    (viewportHeight / 3f).coerceAtLeast(64.dp)

private fun persistEmoticonOrder(groupIndex: Int, entries: List<EmoticonEntry>) {
    runCatching {
        EmoticonOrderStore.saveOrder(groupIndex, IntArray(entries.size) { entries[it].rawIndex })
    }
}

private fun loadOrderSafely(groupIndex: Int, fallbackSize: Int): IntArray {
    return runCatching {
        val loaded = EmoticonOrderStore.loadOrder(groupIndex)
        if (loaded.isNotEmpty()) loaded
        else EmoticonOrderResolver.resolve(EmoticonUtils.getFileNames(groupIndex), null)
    }.getOrElse {
        runCatching {
            EmoticonOrderResolver.resolve(EmoticonUtils.getFileNames(groupIndex), null)
        }.getOrElse { IntArray(fallbackSize) { it } }
    }
}
