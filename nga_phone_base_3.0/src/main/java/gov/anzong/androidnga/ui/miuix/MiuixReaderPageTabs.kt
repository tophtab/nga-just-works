package gov.anzong.androidnga.ui.miuix

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import com.justwen.androidnga.ui.compose.miuix.MiuixCardHorizontalMargin
import com.justwen.androidnga.ui.compose.widget.MiuixTabTrackHeight
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Reader-local five-slot strip: a discrete TabRow index cannot express partial swipes. */
@Composable
internal fun MiuixReaderPageTabs(
    selection: ReaderPaginationSelection,
    pagerState: PagerState,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (selection.pages.isEmpty()) return
    val selected = selection.selected.coerceIn(0, selection.pages.lastIndex)
    val onSelected by rememberUpdatedState(onTabSelected)
    val pagePosition by remember(pagerState) {
        derivedStateOf { readerPagerPosition(pagerState.currentPage, pagerState.currentPageOffsetFraction) }
    }
    // Only a changed data source resets manual scrolling of the strip.
    key(selection.snapGeneration) {
        BoxWithConstraints(
            // The header owns the full-width background, including the gutters around the pill.
            modifier.fillMaxWidth()
                .windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal))
                .padding(horizontal = MiuixCardHorizontalMargin, vertical = 6.dp)
                .height(MiuixTabTrackHeight).clipToBounds(),
        ) {
            val density = LocalDensity.current
            val spacing = 9.dp
            val widthPx = with(density) {
                readerTabWidth(
                    count = selection.pages.size,
                    available = constraints.maxWidth,
                    spacing = spacing.roundToPx().toFloat(),
                    fallback = TabRowDefaults.TabRowMinWidth.toPx(),
                )
            }
            val width = with(density) { widthPx.toDp() }
            val spacingPx = with(density) { spacing.roundToPx() }
            fun viewport(position: Float) = readerPaginationViewport(position, selection.pages.size, widthPx, spacingPx)
            val initial = remember { viewport(selected.toFloat()) }
            val listState = rememberLazyListState(initial.firstVisibleIndex, initial.scrollOffsetPx)
            LaunchedEffect(pagerState, listState, widthPx, spacingPx) {
                snapshotFlow { pagePosition }.collect { position ->
                    val target = viewport(position)
                    if (listState.firstVisibleItemIndex != target.firstVisibleIndex ||
                        listState.firstVisibleItemScrollOffset != target.scrollOffsetPx
                    ) {
                        // A user dragging the strip must not cancel the pager observer.
                        listState.requestScrollToItem(target.firstVisibleIndex, target.scrollOffsetPx)
                    }
                }
            }
            Box(
                Modifier.offset {
                    val info = listState.layoutInfo
                    val anchor = info.visibleItemsInfo.firstOrNull()
                    IntOffset(
                        x = if (anchor == null) 0 else readerTabIndicatorOffset(
                            position = pagePosition,
                            anchorIndex = anchor.index,
                            anchorOffset = anchor.offset,
                            tabWidth = anchor.size,
                            spacing = info.mainAxisItemSpacing,
                        ).roundToInt(),
                        y = 0,
                    )
                }.width(width).fillMaxHeight().testTag("reader-page-indicator")
                    .squircleBackground(MiuixTheme.colorScheme.surfaceContainer, TabRowDefaults.TabRowCornerRadius),
            )
            val inactiveColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
            val activeColor = MiuixTheme.colorScheme.onBackground
            LazyRow(
                state = listState,
                modifier = Modifier.fillMaxSize().semantics {
                    collectionInfo = CollectionInfo(rowCount = 1, columnCount = selection.pages.size)
                },
                horizontalArrangement = Arrangement.spacedBy(spacing),
                verticalAlignment = Alignment.CenterVertically,
                overscrollEffect = null,
            ) {
                itemsIndexed(selection.pages) { index, label ->
                    val isSelected = pagerState.currentPage == index
                    Box(
                        Modifier.width(width).fillMaxHeight()
                            .selectable(
                                selected = isSelected,
                                onClick = { onSelected(index) },
                                role = Role.Tab,
                                interactionSource = null,
                                indication = null,
                            ).semantics {
                                collectionItemInfo = CollectionItemInfo(0, 1, index, 1)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            // Fractional swipes change paint only, not selection or text layout.
                            color = ColorProducer {
                                lerp(inactiveColor, activeColor, (1f - abs(index - pagePosition)).coerceIn(0f, 1f))
                            },
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            fontSize = MiuixTheme.textStyles.body2.fontSize,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
