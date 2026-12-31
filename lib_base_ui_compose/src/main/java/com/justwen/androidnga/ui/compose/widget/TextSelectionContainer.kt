package com.justwen.androidnga.ui.compose.widget

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.collection.LongObjectMap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.MutatorMutex
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.contextmenu.builder.item
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuComponent
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuItem
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuKeys
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuSession
import androidx.compose.foundation.text.contextmenu.modifier.appendTextContextMenuComponents
import androidx.compose.foundation.text.contextmenu.modifier.filterTextContextMenuComponents
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuDataProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuProvider
import androidx.compose.foundation.text.selection.CrossStatus
import androidx.compose.foundation.text.selection.LocalSelectionRegistrar
import androidx.compose.foundation.text.selection.SelectableInfo
import androidx.compose.foundation.text.selection.Selection
import androidx.compose.foundation.text.selection.SelectionAdjustment
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.SelectionLayout
import androidx.compose.foundation.text.selection.SelectionRegistrar
import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.justwen.androidnga.ui.compose.R
import com.justwen.androidnga.ui.compose.expressive.isExpressiveComposition
import kotlin.math.roundToInt
import kotlinx.coroutines.channels.Channel

internal object TextSelectionWebSearchKey

@Immutable
internal data class SelectionToolbarPalette(
    val container: Color,
    val content: Color,
    val border: Color,
)

internal fun selectionToolbarPalette(
    isDark: Boolean,
    expressiveScheme: ColorScheme? = null,
): SelectionToolbarPalette =
    when {
        expressiveScheme != null -> SelectionToolbarPalette(
            container = expressiveScheme.surfaceContainerHighest.copy(alpha = 1f),
            content = expressiveScheme.onSurface.copy(alpha = 1f),
            border = expressiveScheme.outlineVariant.copy(alpha = if (isDark) 0.35f else 0.45f),
        )
        isDark -> SelectionToolbarPalette(
            container = Color(0xFF2C2C2E),
            content = Color(0xFFF2F2F7),
            border = Color(0x26FFFFFF),
        )
        else -> SelectionToolbarPalette(
            container = Color(0xFFFFFFFF),
            content = Color(0xFF1C1B1F),
            border = Color(0x1A000000),
        )
    }

internal fun isAllowedSelectionMenuComponent(component: TextContextMenuComponent): Boolean =
    component.key == TextContextMenuKeys.CopyKey ||
        component.key == TextContextMenuKeys.SelectAllKey ||
        component.key == TextSelectionWebSearchKey

internal fun joinSelectedTextsForSearch(selectedTexts: List<AnnotatedString>): String =
    selectedTexts.joinToString("\n") { it.text }.trim()

internal fun buildWebSearchIntent(query: String): Intent =
    Intent(Intent.ACTION_WEB_SEARCH).apply {
        putExtra(SearchManager.QUERY, query)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

internal fun launchWebSearch(context: Context, query: String): Boolean =
    try {
        context.startActivity(buildWebSearchIntent(query))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

internal fun calculateSelectionToolbarOffset(
    selectionBoundsInWindow: IntRect,
    windowSize: IntSize,
    popupSize: IntSize,
    horizontalMarginPx: Int,
    topSafeMarginPx: Int,
    bottomSafeMarginPx: Int,
    gapAbovePx: Int,
    gapBelowPx: Int,
): IntOffset {
    val maxX = (windowSize.width - popupSize.width - horizontalMarginPx).coerceAtLeast(horizontalMarginPx)
    val minX = horizontalMarginPx.coerceAtMost(maxX)
    val centeredX = selectionBoundsInWindow.left + (selectionBoundsInWindow.width - popupSize.width) / 2
    val x = centeredX.coerceIn(minX, maxX)

    val minY = topSafeMarginPx
    val maxY = (windowSize.height - popupSize.height - bottomSafeMarginPx).coerceAtLeast(minY)
    val aboveY = selectionBoundsInWindow.top - popupSize.height - gapAbovePx
    val belowY = selectionBoundsInWindow.bottom + gapBelowPx
    val y = when {
        aboveY >= minY -> aboveY.coerceAtMost(maxY)
        belowY <= maxY -> belowY.coerceAtLeast(minY)
        else -> minY
    }
    return IntOffset(x, y)
}

private class OpaqueSelectionToolbarProvider : TextContextMenuProvider {
    private val mutatorMutex = MutatorMutex()
    var activeSession by mutableStateOf<Session?>(null)
        private set

    override suspend fun showTextContextMenu(dataProvider: TextContextMenuDataProvider) {
        val session = Session(dataProvider)
        mutatorMutex.mutate {
            try {
                activeSession = session
                session.awaitClose()
            } finally {
                activeSession = null
            }
        }
    }

    class Session(val dataProvider: TextContextMenuDataProvider) : TextContextMenuSession {
        private val closeChannel = Channel<Unit>(Channel.CONFLATED)

        override fun close() {
            closeChannel.trySend(Unit)
        }

        suspend fun awaitClose() {
            closeChannel.receive()
        }
    }
}

/**
 * Compose's `SelectionAdjustment.Word` re-applies `getWordBoundary` to the non-dragged anchor on
 * every drag update. For non-space-delimited scripts (such as CJK or punctuation-adjacent words),
 * `WordIterator.getPrevWordBeginningOnTwoWordsBoundary` steps backward across adjacent word
 * boundaries on each touch jitter event, marching the left handle to the start of the paragraph.
 *
 * Keeping the initial anchor word fixed and only snapping the actively dragged edge eliminates
 * that feedback loop while preserving normal drag-to-expand in both directions and across blocks.
 */
internal fun adjustWordSelectionWithFixedAnchor(
    layout: SelectionLayout,
    anchor: Selection,
): Selection {
    val anchorInfo = layout.infoForSelectable(anchor.start.selectableId)
        ?: return SelectionAdjustment.Word.adjust(layout)
    if (anchor.end.offset > anchorInfo.textLength) return SelectionAdjustment.Word.adjust(layout)

    val dragInfo = layout.endInfo
    val rawDragOffset = dragInfo.rawEndHandleOffset
    val isCrossed = if (dragInfo.selectableId == anchor.start.selectableId) {
        when {
            rawDragOffset < anchor.start.offset -> true
            rawDragOffset > anchor.end.offset -> false
            else -> return anchor
        }
    } else {
        layout.crossStatus == CrossStatus.CROSSED
    }
    return Selection(
        start = if (isCrossed) anchor.end else anchor.start,
        end = dragInfo.wordBoundaryAnchor(rawDragOffset, layout.endSlot, useStart = isCrossed),
        handlesCrossed = isCrossed,
    )
}

private fun SelectableInfo.wordBoundaryAnchor(
    rawOffset: Int,
    slot: Int,
    useStart: Boolean,
): Selection.AnchorInfo {
    if (slot != this.slot) return anchorForOffset(rawOffset)
    val boundary = textLayoutResult.getWordBoundary(rawOffset)
    return anchorForOffset(if (useStart) boundary.start else boundary.end)
}

private fun captureSingleSelection(subselections: LongObjectMap<Selection>): Selection? {
    if (subselections.size != 1) return null
    var captured: Selection? = null
    subselections.forEachValue { selection -> captured = selection }
    val selection = captured ?: return null
    if (selection.start.selectableId != selection.end.selectableId) return null
    return if (selection.handlesCrossed) {
        Selection(start = selection.end, end = selection.start, handlesCrossed = false)
    } else {
        selection
    }
}

internal class AnchorPreservingSelectionRegistrar(
    private val delegate: SelectionRegistrar,
) : SelectionRegistrar by delegate {
    private var initialWordAnchor: Selection? = null

    override fun notifySelectionUpdateStart(
        layoutCoordinates: LayoutCoordinates,
        startPosition: Offset,
        adjustment: SelectionAdjustment,
        isInTouchMode: Boolean,
    ) {
        initialWordAnchor = null
        delegate.notifySelectionUpdateStart(
            layoutCoordinates = layoutCoordinates,
            startPosition = startPosition,
            adjustment = adjustment,
            isInTouchMode = isInTouchMode,
        )
        if (adjustment == SelectionAdjustment.Word) {
            initialWordAnchor = captureSingleSelection(delegate.subselections)
        }
    }

    override fun notifySelectionUpdate(
        layoutCoordinates: LayoutCoordinates,
        newPosition: Offset,
        previousPosition: Offset,
        isStartHandle: Boolean,
        adjustment: SelectionAdjustment,
        isInTouchMode: Boolean,
    ): Boolean {
        val anchor = initialWordAnchor
        val effectiveAdjustment = if (
            anchor != null &&
            !isStartHandle &&
            adjustment == SelectionAdjustment.Word
        ) {
            SelectionAdjustment { layout -> adjustWordSelectionWithFixedAnchor(layout, anchor) }
        } else {
            adjustment
        }
        return delegate.notifySelectionUpdate(
            layoutCoordinates = layoutCoordinates,
            newPosition = newPosition,
            previousPosition = previousPosition,
            isStartHandle = isStartHandle,
            adjustment = effectiveAdjustment,
            isInTouchMode = isInTouchMode,
        )
    }

    override fun notifySelectionUpdateEnd() {
        initialWordAnchor = null
        delegate.notifySelectionUpdateEnd()
    }
}

/**
 * [SelectionContainer] whose floating selection toolbar keeps only Copy, Select All, and
 * Web Search in fixed order, rendered with an opaque surface so it stays legible on ROMs
 * (such as HyperOS 2) where the platform floating ActionMode resolves a transparent fill.
 */
@Composable
fun TextSelectionContainer(
    modifier: Modifier = Modifier,
    state: SelectionState = rememberSelectionState(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val webSearchLabel = stringResource(R.string.selection_web_search)
    val toolbarProvider = remember { OpaqueSelectionToolbarProvider() }
    var anchorCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }

    CompositionLocalProvider(LocalTextContextMenuToolbarProvider provides toolbarProvider) {
        Box(modifier = modifier.onGloballyPositioned { anchorCoordinates = it }) {
            SelectionContainer(
                state = state,
                modifier = Modifier
                    .filterTextContextMenuComponents(::isAllowedSelectionMenuComponent)
                    .appendTextContextMenuComponents {
                        val query = joinSelectedTextsForSearch(state.selectedTexts)
                        if (query.isNotEmpty()) {
                            item(
                                key = TextSelectionWebSearchKey,
                                label = webSearchLabel,
                            ) {
                                if (launchWebSearch(context, query)) {
                                    state.clear()
                                    close()
                                }
                            }
                        }
                    },
            ) {
                val parentRegistrar = LocalSelectionRegistrar.current
                val stableRegistrar = remember(parentRegistrar) {
                    parentRegistrar?.let(::AnchorPreservingSelectionRegistrar)
                }
                CompositionLocalProvider(
                    LocalSelectionRegistrar provides stableRegistrar,
                    content = content,
                )
            }

            toolbarProvider.activeSession?.let { activeSession ->
                OpaqueSelectionToolbarPopup(
                    session = activeSession,
                    dataProvider = activeSession.dataProvider,
                    anchorLayoutCoordinates = { anchorCoordinates },
                )
            }
        }
    }
}

@Composable
private fun OpaqueSelectionToolbarPopup(
    session: TextContextMenuSession,
    dataProvider: TextContextMenuDataProvider,
    anchorLayoutCoordinates: () -> LayoutCoordinates?,
) {
    val items by remember(dataProvider) {
        derivedStateOf { dataProvider.data().components.filterIsInstance<TextContextMenuItem>() }
    }
    if (items.isEmpty()) return

    val density = LocalDensity.current
    val statusBarTopPx = WindowInsets.statusBars.getTop(density)
    val navBarBottomPx = WindowInsets.navigationBars.getBottom(density)
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.surface.luminance() < 0.5f
    val palette = selectionToolbarPalette(
        isDark = isDark,
        expressiveScheme = if (isExpressiveComposition) colorScheme else null,
    )
    val shape = RoundedCornerShape(50)

    val positionProvider = remember(dataProvider, anchorLayoutCoordinates, density, statusBarTopPx, navBarBottomPx) {
        val horizontalMarginPx = with(density) { 4.dp.roundToPx() }
        val topSafeMarginPx = statusBarTopPx + with(density) { 4.dp.roundToPx() }
        val bottomSafeMarginPx = navBarBottomPx + with(density) { 4.dp.roundToPx() }
        val gapAbovePx = with(density) { 2.dp.roundToPx() }
        val gapBelowPx = with(density) { 18.dp.roundToPx() }

        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                val coords = anchorLayoutCoordinates()?.takeIf { it.isAttached } ?: return IntOffset.Zero
                val localBounds = dataProvider.contentBounds(coords)
                val selectionInWindow = IntRect(
                    left = anchorBounds.left + localBounds.left.roundToInt(),
                    top = anchorBounds.top + localBounds.top.roundToInt(),
                    right = anchorBounds.left + localBounds.right.roundToInt(),
                    bottom = anchorBounds.top + localBounds.bottom.roundToInt(),
                )
                return calculateSelectionToolbarOffset(
                    selectionBoundsInWindow = selectionInWindow,
                    windowSize = windowSize,
                    popupSize = popupContentSize,
                    horizontalMarginPx = horizontalMarginPx,
                    topSafeMarginPx = topSafeMarginPx,
                    bottomSafeMarginPx = bottomSafeMarginPx,
                    gapAbovePx = gapAbovePx,
                    gapBelowPx = gapBelowPx,
                )
            }
        }
    }

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = { session.close() },
        properties = PopupProperties(focusable = false, clippingEnabled = true),
    ) {
        // Reserve padding around the capsule so the elevation shadow is not clipped by the Popup surface.
        Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier
                    .testTag("selection_toolbar_capsule")
                    .height(48.dp)
                    .shadow(elevation = 8.dp, shape = shape, clip = false)
                    .background(color = palette.container, shape = shape)
                    .border(BorderStroke(0.5.dp, palette.border), shape)
                    .clip(shape)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEach { menuItem ->
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .clip(shape)
                            .clickable { menuItem.onClick(session) }
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            text = menuItem.label,
                            style = TextStyle(
                                color = palette.content,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
