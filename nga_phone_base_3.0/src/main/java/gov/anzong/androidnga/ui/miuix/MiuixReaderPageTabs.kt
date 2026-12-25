package gov.anzong.androidnga.ui.miuix

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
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
import kotlin.math.roundToInt
import com.justwen.androidnga.ui.compose.widget.MiuixTabTrackHeight
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Reader-local rc01 TabRow presentation: same geometry, colors, labels and Tab semantics.
 * Its private integer indicator cannot animate; its last-settled scroll target also snaps on
 * rapid A→B→A. Keep one cancelable effect for each motion and record targets before suspension.
 */
@Composable
internal fun MiuixReaderPageTabs(
    selection: ReaderPaginationSelection,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (selection.pages.isEmpty()) return
    val selected = selection.selected.coerceIn(0, selection.pages.lastIndex)
    val onSelected by rememberUpdatedState(onTabSelected)
    // A real source/restore change disposes both old jobs and their LazyListState.
    // Equal observer echoes and further clicks keep this owner and retarget from the current frame.
    key(selection.snapGeneration) {
        val listState = rememberLazyListState(initialFirstVisibleItemIndex = selected)
        val indicator = remember { Animatable(selected.toFloat()) }
        val scrollTarget = remember { ReaderPaginationMotionTarget(selected) }
        LaunchedEffect(selected) {
            if (selection.animate) {
                indicator.animateTo(selected.toFloat(), tween(200, easing = FastOutSlowInEasing))
            } else {
                indicator.snapTo(selected.toFloat())
            }
        }
        BoxWithConstraints(
            modifier.fillMaxWidth().height(MiuixTabTrackHeight)
                .background(MiuixTheme.colorScheme.surface).clipToBounds(),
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
            LaunchedEffect(selected, constraints.maxWidth, widthPx) {
                val offset = -((constraints.maxWidth - widthPx) / 2)
                if (scrollTarget.shouldAnimate(selected, selection.animate)) {
                    listState.animateScrollToItem(selected, offset)
                } else {
                    listState.scrollToItem(selected, offset)
                }
            }
            Box(
                Modifier.offset {
                    val info = listState.layoutInfo
                    val anchor = info.visibleItemsInfo.firstOrNull()
                    IntOffset(
                        x = if (anchor == null) 0 else readerTabIndicatorOffset(
                            position = indicator.value,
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
                    val isSelected = selected == index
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
                            color = if (isSelected) MiuixTheme.colorScheme.onBackground else MiuixTheme.colorScheme.onSurfaceVariantSummary,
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
