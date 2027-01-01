package gov.anzong.androidnga.ui.miuix

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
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
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import com.justwen.androidnga.ui.compose.widget.BoardSegmentGap
import com.justwen.androidnga.ui.compose.widget.boardSegmentIndicator
import com.justwen.androidnga.ui.compose.widget.boardSegmentTrack
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Reader-local adaptive strip: a discrete TabRow index cannot express partial swipes. */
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
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val styles = MiuixTheme.textStyles
    // Numeric labels may be sparse. Bound both styles by the widest digit, not pages.size.
    val digits = remember(selection.pages) { selection.pages.maxOf { it.length } }
    val labelBox = remember(measurer, styles.body2, styles.subtitle, digits) {
        val sizes = listOf(styles.body2, styles.subtitle).map { style ->
            val run = measurer.measure("0123456789", style, maxLines = 1, softWrap = false)
            val widest = (0..9).maxOf { run.getBoundingBox(it).width }
            IntSize(ceil(widest * digits).toInt(), run.size.height)
        }
        IntSize(sizes.maxOf { it.width }, sizes.maxOf { it.height })
    }
    val trackHeight = with(density) { labelBox.height.toDp() + 4.dp }
    // Only a changed data source resets manual scrolling of the strip.
    key(selection.snapGeneration) {
        BoxWithConstraints(
            modifier
                .windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal))
                .boardSegmentTrack(trackHeight),
        ) {
            val spacing = BoardSegmentGap
            val spacingPx = with(density) { spacing.roundToPx() }
            val slots = readerVisibleSlots(
                selection.pages.size, constraints.maxWidth, spacingPx,
                labelBox.width + with(density) { 8.dp.roundToPx() },
            )
            val widthPx = with(density) {
                readerTabWidth(
                    count = slots,
                    available = constraints.maxWidth,
                    spacing = spacingPx.toFloat(),
                    fallback = TabRowDefaults.TabRowMinWidth.toPx(),
                )
            }
            val width = with(density) { widthPx.toDp() }
            fun viewport(position: Float) = readerPaginationViewport(position, selection.pages.size, widthPx, spacingPx, slots)
            val initial = remember { viewport(selected.toFloat()) }
            val listState = rememberLazyListState(initial.firstVisibleIndex, initial.scrollOffsetPx)
            LaunchedEffect(pagerState, listState, widthPx, spacingPx, slots) {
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
                    .boardSegmentIndicator(),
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
                            style = if (isSelected) MiuixTheme.textStyles.subtitle else MiuixTheme.textStyles.body2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
