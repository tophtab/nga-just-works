package gov.anzong.androidnga.ui.post

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.justwen.androidnga.ui.compose.classic.ClassicDivider
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import gov.anzong.androidnga.common.util.EmoticonOrderResolver
import gov.anzong.androidnga.common.util.EmoticonOrderStore
import gov.anzong.androidnga.common.util.EmoticonUtils
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Immutable
private data class EmoticonEntry(
    val code: String,
    val name: String,
    val assetUri: String,
    val needsLightBackdropInDark: Boolean,
)

@Immutable
private data class EmoticonGroupData(
    val key: String,
    val label: String,
    val items: List<EmoticonEntry>,
)

@Composable
fun PostEmoticonPanel(
    isMiuixStyle: Boolean,
    onInsertEmoticon: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val groups = remember { loadOrderedEmoticonGroups() }
    if (isMiuixStyle) {
        MiuixPostEmoticonPanel(groups = groups, onInsertEmoticon = onInsertEmoticon, modifier = modifier)
    } else {
        ClassicPostEmoticonPanel(groups = groups, onInsertEmoticon = onInsertEmoticon, modifier = modifier)
    }
}

@Composable
private fun ClassicPostEmoticonPanel(
    groups: List<EmoticonGroupData>,
    onInsertEmoticon: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalClassicColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pageCount = groups.size.coerceAtLeast(1)
    val pagerState = rememberPagerState(initialPage = 0) { pageCount }
    val tabScrollState = rememberScrollState()

    LaunchedEffect(pagerState.currentPage, pageCount) {
        if (pageCount > 1 && tabScrollState.maxValue > 0) {
            val target = (tabScrollState.maxValue * pagerState.currentPage) / (pageCount - 1)
            tabScrollState.animateScrollTo(target)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(260.dp)
            .background(colors.windowBackground),
    ) {
        ClassicDivider()

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) { pageIndex ->
            val group = groups.getOrNull(pageIndex) ?: return@HorizontalPager
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(4.dp),
            ) {
                items(
                    items = group.items,
                    key = { it.code },
                ) { entry ->
                    val cellBg = if (colors.isDark && entry.needsLightBackdropInDark) {
                        Color.White
                    } else {
                        Color.Transparent
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(72.dp)
                            .clickable { onInsertEmoticon(entry.code) }
                            .padding(10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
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

        ClassicDivider()

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .background(colors.windowBackground)
                .horizontalScroll(tabScrollState),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            groups.forEachIndexed { index, group ->
                val isSelected = index == pagerState.currentPage
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .drawBehind {
                            if (isSelected) {
                                val h = 2.dp.toPx()
                                drawRect(
                                    color = colors.accent,
                                    topLeft = Offset(0f, size.height - h),
                                    size = Size(size.width, h),
                                )
                            }
                        }
                        .clickable {
                            scope.launch { pagerState.animateScrollToPage(index) }
                        }
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = group.label,
                        color = if (isSelected) colors.accent else colors.textSecondary,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun MiuixPostEmoticonPanel(
    groups: List<EmoticonGroupData>,
    onInsertEmoticon: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val panelSurface = MiuixTheme.colorScheme.surface
    val tabBarSurface = MiuixTheme.colorScheme.surfaceContainer
    val selectedTabBg = MiuixTheme.colorScheme.primary
    val selectedTabText = MiuixTheme.colorScheme.onPrimary
    val unselectedTabText = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val dividerColor = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.16f)
    val isDark = panelSurface.luminance() < 0.5f

    var selectedGroupIndex by rememberSaveable { mutableIntStateOf(0) }
    val safeGroupIndex = selectedGroupIndex.coerceIn(0, (groups.size - 1).coerceAtLeast(0))
    val activeGroup = groups.getOrNull(safeGroupIndex)
    val context = LocalContext.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(252.dp)
            .background(panelSurface),
    ) {
        HorizontalDivider(thickness = 0.5.dp, color = dividerColor)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(tabBarSurface)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            groups.forEachIndexed { index, group ->
                val isSelected = index == safeGroupIndex
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isSelected) selectedTabBg else Color.Transparent)
                        .clickable { selectedGroupIndex = index }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = group.label,
                        color = if (isSelected) selectedTabText else unselectedTabText,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        HorizontalDivider(thickness = 0.5.dp, color = dividerColor)

        if (activeGroup != null) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 52.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(
                    items = activeGroup.items,
                    key = { it.code },
                ) { entry ->
                    val cellBg = if (isDark && entry.needsLightBackdropInDark) {
                        Color.White.copy(alpha = 0.92f)
                    } else {
                        Color.Transparent
                    }
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onInsertEmoticon(entry.code) }
                            .padding(4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(6.dp))
                                .background(cellBg)
                                .padding(2.dp),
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
}

private fun loadOrderedEmoticonGroups(): List<EmoticonGroupData> {
    val labels = EmoticonUtils.EMOTICON_LABEL
    val urls = EmoticonUtils.EMOTICON_URL
    val count = minOf(labels.size, urls.size)
    return List(count) { groupIndex ->
        val groupKey = labels[groupIndex].getOrElse(0) { "" }
        val groupLabel = labels[groupIndex].getOrElse(1) { groupKey }
        val rawGroup = urls[groupIndex]
        val order = loadOrderSafely(groupIndex, rawGroup.size)
        val needsLightBackdrop = groupKey == "ac" || groupKey == "a2" || groupKey == "dt"
        val entries = buildList(order.size) {
            for (rawIndex in order) {
                if (rawIndex !in rawGroup.indices) continue
                val tuple = rawGroup[rawIndex]
                if (tuple.size < 2) continue
                val name = tuple[0]
                val fileName = tuple[1].substringAfterLast('/')
                add(
                    EmoticonEntry(
                        code = "[s:$groupKey:$name]",
                        name = name,
                        assetUri = "file:///android_asset/$groupKey/$fileName",
                        needsLightBackdropInDark = needsLightBackdrop,
                    ),
                )
            }
        }
        EmoticonGroupData(
            key = groupKey,
            label = groupLabel,
            items = entries,
        )
    }
}

private fun loadOrderSafely(groupIndex: Int, fallbackSize: Int): IntArray {
    return try {
        val loaded = EmoticonOrderStore.loadOrder(groupIndex)
        if (loaded.isNotEmpty()) {
            loaded
        } else {
            EmoticonOrderResolver.resolve(EmoticonUtils.getFileNames(groupIndex), null)
        }
    } catch (_: Throwable) {
        try {
            EmoticonOrderResolver.resolve(EmoticonUtils.getFileNames(groupIndex), null)
        } catch (_: Throwable) {
            IntArray(fallbackSize) { it }
        }
    }
}
