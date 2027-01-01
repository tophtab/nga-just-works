package sp.phone.ui.fragment

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.os.BundleCompat
import com.justwen.androidnga.base.router.AppRouter
import com.justwen.androidnga.ui.compose.classic.ClassicDimens
import com.justwen.androidnga.ui.compose.classic.ClassicSwitch
import com.justwen.androidnga.ui.compose.classic.ClassicTextStyles
import com.justwen.androidnga.ui.compose.classic.ClassicTheme
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.miuix.MiuixFragment
import com.justwen.androidnga.ui.compose.miuix.MiuixGroupCard
import com.justwen.androidnga.ui.compose.miuix.MiuixNavIcon
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.MiuixPageContent
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.isMiuixHost
import com.justwen.androidnga.ui.compose.miuix.miuixListPadding
import gov.anzong.androidnga.arouter.ARouterConstants
import sp.phone.common.UserManagerImpl
import sp.phone.mvp.model.entity.SubBoard
import sp.phone.param.ParamKey
import sp.phone.task.SubBoardOrderResolver
import sp.phone.task.SubBoardOrderStore
import sp.phone.task.SubBoardSubscriptionOperations
import sp.phone.task.SubBoardSubscriptionState
import sp.phone.task.SubscribeSubBoardTask
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.IdentityHashMap

class BoardSubListFragment : BaseFragment(), MiuixFragment, SubBoardSubscriptionOperations.Observer {
    private val orderStore = SubBoardOrderStore.getInstance()
    private var orderEnabled = false
    private var orderScope: SubBoardOrderStore.Scope? = null
    private var orderSessionToken: String? = null
    private var orderDrag: SubBoardOrderResolver.Drag? = null
    private var dragScope: SubBoardOrderStore.Scope? = null
    private var dragSessionToken: String? = null
    private var dragInitialKeys: List<String>? = null
    private var orderSaved = false
    private var subscriptionSaved = false

    private lateinit var subscriptionSession: SubBoardSubscriptionOperations.Session
    private var boardList: MutableList<SubBoard> = ArrayList()
    private val subscribeTask = SubscribeSubBoardTask()
    private val subscriptionState = SubBoardSubscriptionState()

    private var pageTitle = ""
    private var uiBoards by mutableStateOf<List<SubBoard>>(emptyList())
    private var uiRevision by mutableIntStateOf(0)
    private var dragResetSignal by mutableIntStateOf(0)
    private val itemKeyIds = IdentityHashMap<SubBoard, Long>()
    private var nextItemKeyId = 1L

    override fun onCreate(savedInstanceState: Bundle?) {
        val bundle = arguments
        pageTitle = "${bundle?.getString(ParamKey.KEY_TITLE).orEmpty()} - 子板块"
        setTitle(pageTitle)
        subscriptionSession = SubBoardSubscriptionOperations.session()
        orderEnabled = BoardSubTabs.isEnabled()
        orderScope = currentOrderScope()
        orderSessionToken = bundle?.getString(EXTRA_SUBSCRIPTION_SESSION) ?: subscriptionSession.resultToken()
        val rawBoards: List<SubBoard>? = bundle?.let {
            BundleCompat.getParcelableArrayList(it, EXTRA_SUB_BOARDS, SubBoard::class.java)
        }
        boardList = if (orderEnabled) orderStore.project(orderScope, rawBoards) else ArrayList(rawBoards.orEmpty())
        val parentFid = bundle?.getInt(ParamKey.KEY_FID) ?: 0
        subscriptionState.attach(parentFid, subscriptionSession, boardList)
        SubBoardSubscriptionOperations.observe(subscriptionSession, parentFid, this)
        syncUiState()
        super.onCreate(savedInstanceState)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val miuixHost = isMiuixHost(activity)
        return ComposeView(inflater.context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val body: @Composable (MiuixPageContent?) -> Unit = { page ->
                    SubBoardListContent(
                        boards = uiBoards, revision = uiRevision, orderEnabled = orderEnabled,
                        miuixStyle = miuixHost, miuixPage = page, dragResetSignal = dragResetSignal,
                        itemKey = { itemKeyIds.getOrPut(it) { nextItemKeyId++ } },
                        isChecked = subscriptionState::checkedFor,
                        isEnabled = { !subscriptionState.isPending(it) },
                        onBoardClick = ::onBoardClick, onToggleSubscription = ::onToggleSubscription,
                        onDragStart = ::startOrderDrag, onDragMove = ::moveOrderDrag,
                        onDragEnd = ::finishOrderDrag, onDragCancel = ::cancelOrderDrag,
                    )
                }
                if (miuixHost) {
                    NgaMiuixTheme {
                        MiuixPage(pageTitle, navIcon = MiuixNavIcon.Back, onNavigationClick = { activity?.onBackPressedDispatcher?.onBackPressed() }) { body(it) }
                    }
                } else {
                    ClassicTheme {
                        Box(Modifier.fillMaxSize().background(LocalClassicColors.current.windowBackground)) {
                            body(null)
                        }
                    }
                }
            }
        }
    }

    private fun syncUiState() { uiBoards = ArrayList(boardList); uiRevision++ }

    private fun currentOrderScope() = SubBoardOrderStore.Scope(
        UserManagerImpl.getInstance().userId,
        arguments?.getInt(ParamKey.KEY_FID) ?: 0,
        arguments?.getInt(ParamKey.KEY_STID) ?: 0,
    )

    private fun isOrderScopeCurrent(): Boolean =
        SubBoardSubscriptionOperations.isCurrent(subscriptionSession) &&
            orderStore.matches(orderScope, orderSessionToken, currentOrderScope())

    private fun isDragCurrent(): Boolean = orderDrag?.let {
        it.isCurrent(boardList) && isOrderScopeCurrent() && orderStore.matches(dragScope, dragSessionToken, currentOrderScope())
    } == true

    private fun startOrderDrag(index: Int): Boolean {
        if (orderDrag != null || !orderEnabled || !isOrderScopeCurrent() || index !in boardList.indices || subscriptionState.isPending(boardList[index])) return false
        orderDrag = SubBoardOrderResolver.Drag(boardList)
        dragScope = orderScope
        dragSessionToken = orderSessionToken
        dragInitialKeys = SubBoardOrderResolver.keys(boardList)
        return true
    }

    private fun moveOrderDrag(from: Int, to: Int): Boolean {
        val drag = orderDrag
        if (drag == null || !isDragCurrent()) { cancelOrderDrag(); return false }
        if (from !in boardList.indices || to !in boardList.indices || !drag.move(boardList, from, to)) return false
        syncUiState()
        return true
    }

    private fun finishOrderDrag() {
        val drag = orderDrag
        if (drag == null || !isDragCurrent()) { cancelOrderDrag(); return }
        if (!drag.changed(boardList)) { drag.finish(); clearDragOwner(); return }
        val scope = dragScope
        val token = dragSessionToken
        clearDragOwner()
        if (orderStore.save(scope, token, currentOrderScope(), boardList)) {
            drag.finish(); orderSaved = true; publishSavedResult()
        } else if (drag.cancel(boardList)) syncUiState()
    }

    private fun clearDragOwner() {
        val hadActiveDrag = orderDrag != null
        orderDrag = null; dragScope = null; dragSessionToken = null; dragInitialKeys = null
        dragResetSignal = nextSubBoardDragResetSignal(dragResetSignal, hadActiveDrag)
    }

    private fun cancelOrderDrag() {
        val drag = orderDrag
        clearDragOwner()
        if (drag != null && drag.cancel(boardList)) syncUiState()
    }

    fun resetData(currentMetadata: List<SubBoard>?) {
        cancelOrderDrag()
        boardList = if (orderEnabled) orderStore.project(currentOrderScope(), currentMetadata) else ArrayList(currentMetadata.orEmpty())
        syncUiState()
    }

    private fun onBoardClick(board: SubBoard) {
        if (subscriptionState.isPending(board)) return
        AppRouter.build(ARouterConstants.ACTIVITY_TOPIC_LIST)
            .withString(ParamKey.KEY_TITLE, board.name).withInt(ParamKey.KEY_FID, board.fid)
            .withInt(ParamKey.KEY_STID, board.stid).navigation(context)
    }

    private fun onToggleSubscription(board: SubBoard) {
        if (subscriptionState.isPending(board)) return
        val change = subscriptionState.begin(board) ?: return
        notifyBoardChanged(board)
        subscriptionState.submit(board, change, subscribeTask, change.isTargetChecked())
    }

    override fun onSubscriptionsChanged(saved: Boolean) {
        val currentActivity = activity?.takeUnless { it.isFinishing || it.isDestroyed } ?: return
        if (!subscriptionState.isCurrent()) {
            cancelOrderDrag()
            currentActivity.setResult(Activity.RESULT_CANCELED)
        } else {
            subscriptionState.project(boardList)
            if (saved) { subscriptionSaved = true; publishSavedResult() }
        }
        boardList.forEach(::notifyBoardChanged)
    }

    private fun publishSavedResult() {
        val currentActivity = activity?.takeUnless { it.isFinishing || it.isDestroyed } ?: return
        if (!subscriptionState.isCurrent()) return
        val args = arguments ?: return
        val parent = args.getInt(ParamKey.KEY_FID)
        var committedOrder: List<SubBoard> = if (orderDrag == null) boardList else SubBoardOrderResolver.project(boardList, dragInitialKeys)
        if (orderEnabled) committedOrder = orderStore.project(orderScope, committedOrder)

        currentActivity.setResult(Activity.RESULT_OK, Intent().apply {
            putExtra(ParamKey.KEY_FID, parent)
            putExtra(ParamKey.KEY_STID, args.getInt(ParamKey.KEY_STID))
            putExtra(EXTRA_SUBSCRIPTION_SESSION, subscriptionSession.resultToken())
            putExtra(EXTRA_ORDER_CHANGED, orderSaved)
            putExtra(EXTRA_SUBSCRIPTION_CHANGED, subscriptionSaved)
            putParcelableArrayListExtra(EXTRA_SUB_BOARDS, SubBoardSubscriptionOperations.snapshot(subscriptionSession, parent, committedOrder, false))
        })
    }

    override fun onBackPressed(): Boolean = false
    private fun notifyBoardChanged(board: SubBoard) { if (boardList.any { it === board }) uiRevision++ }
    override fun onPause() { cancelOrderDrag(); super.onPause() }
    override fun onDestroyView() { cancelOrderDrag(); super.onDestroyView() }
    override fun onDestroy() { SubBoardSubscriptionOperations.unobserve(this); super.onDestroy() }
    override fun onDetach() { SubBoardSubscriptionOperations.unobserve(this); super.onDetach() }

    companion object {
        const val EXTRA_SUB_BOARDS = "subBoard"
        const val EXTRA_SUBSCRIPTION_SESSION = "subBoardSession"
        const val EXTRA_ORDER_CHANGED = "subBoardOrderChanged"
        const val EXTRA_SUBSCRIPTION_CHANGED = "subBoardSubscriptionChanged"
    }
}

/** Pointer Y starts at the viewport edge; item offsets start after the before-content padding. */
internal fun subBoardRowContains(pointerY: Float, viewportStart: Int, offset: Int, size: Int): Boolean {
    val y = pointerY + viewportStart
    return y >= offset && y < offset + size
}

internal fun nextSubBoardDragResetSignal(signal: Int, hadActiveDrag: Boolean): Int =
    if (hadActiveDrag) signal + 1 else signal

// Keep visual movement separate from the guarded order transaction in the fragment.
private class SubBoardLift(val key: Any, var index: Int, var pointerY: Float) {
    var translation by mutableFloatStateOf(0f)
    var displacement = 0f
    var settling by mutableStateOf(false)
}

@Composable
internal fun SubBoardListContent(
    boards: List<SubBoard>,
    revision: Int,
    orderEnabled: Boolean,
    miuixStyle: Boolean,
    miuixPage: MiuixPageContent?,
    dragResetSignal: Int,
    itemKey: (SubBoard) -> Long,
    isChecked: (SubBoard) -> Boolean,
    isEnabled: (SubBoard) -> Boolean,
    onBoardClick: (SubBoard) -> Unit,
    onToggleSubscription: (SubBoard) -> Unit,
    onDragStart: (Int) -> Boolean,
    onDragMove: (Int, Int) -> Boolean,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
) {
    // The subscription registry mutates in place. A revision must invalidate the values
    // consumed by the lazy items, not just recompose the owner of the LazyColumn.
    val switches = remember(boards, revision, isChecked, isEnabled) {
        boards.map { board -> isChecked(board) to isEnabled(board) }
    }
    val lazyListState = rememberLazyListState()
    val density = LocalDensity.current
    val edgeZonePx = remember(density) { with(density) { 72.dp.toPx() } }
    val maxScrollStepPx = remember(density) { with(density) { 14.dp.toPx() } }
    var lifted by remember { mutableStateOf<SubBoardLift?>(null) }
    val dragging = lifted?.takeUnless { it.settling }
    LaunchedEffect(dragResetSignal) {
        if (lifted?.settling != true) lifted = null
    }
    LaunchedEffect(lifted, dragging) {
        val row = lifted ?: return@LaunchedEffect
        if (!row.settling) return@LaunchedEffect
        animate(row.translation, 0f, animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f)) { y, _ ->
            row.translation = y
        }
        if (lifted === row) lifted = null
    }

    val latestBoards by rememberUpdatedState(boards)
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnDragMove by rememberUpdatedState(onDragMove)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)
    val latestOnDragCancel by rememberUpdatedState(onDragCancel)

    fun moveRow(row: SubBoardLift, dy: Float) {
        if (dy == 0f) return
        row.translation += dy
        row.displacement += dy
        val visible = lazyListState.layoutInfo.visibleItemsInfo
        val item = visible.firstOrNull { it.key == row.key && it.index == row.index } ?: return
        // Only cross neighbours in the direction of travel. Use their real midpoints so a
        // tall description cannot pull the dragged card back on the very next frame.
        val top = item.offset + row.translation
        val target = if (dy > 0) {
            visible.lastOrNull { it.index > row.index && it.index in latestBoards.indices &&
                top + item.size > it.offset + it.size / 2f }
        } else {
            visible.firstOrNull { it.index < row.index && top < it.offset + it.size / 2f }
        } ?: return
        if (!latestOnDragMove(row.index, target.index)) return
        val first = lazyListState.firstVisibleItemIndex
        if (row.index == first || target.index == first) {
            lazyListState.requestScrollToItem(first, lazyListState.firstVisibleItemScrollOffset)
        }
        // The list removes then inserts. Moving down ends at the *bottom* of the target slot.
        val newTop = if (row.index < target.index) target.offset + target.size - item.size else target.offset
        row.translation += item.offset - newTop
        row.index = target.index
    }

    fun drop(cancel: Boolean) {
        val row = lifted?.takeUnless { it.settling } ?: return
        row.settling = true
        if (cancel) {
            row.translation = row.displacement
            latestOnDragCancel()
        } else latestOnDragEnd()
    }

    LaunchedEffect(dragging) {
        val row = dragging ?: return@LaunchedEffect
        var previousFrame = withFrameNanos { it }
        while (lifted === row && !row.settling) {
            val frame = withFrameNanos { it }
            val frameStep = ((frame - previousFrame) / 16_666_667f).coerceIn(0f, 2f)
            previousFrame = frame
            val pointerY = row.pointerY
            val layoutInfo = lazyListState.layoutInfo
            val viewportHeight = layoutInfo.viewportSize.height.toFloat()
            val topEdgeThreshold = layoutInfo.beforeContentPadding.toFloat() + edgeZonePx
            val bottomEdgeThreshold = viewportHeight - layoutInfo.afterContentPadding.toFloat() - edgeZonePx
            if (pointerY >= 0f && viewportHeight > 0f) {
                val delta = when {
                    pointerY < topEdgeThreshold -> {
                        val factor = ((topEdgeThreshold - pointerY) / edgeZonePx).coerceIn(0.15f, 1f)
                        -maxScrollStepPx * factor
                    }
                    pointerY > bottomEdgeThreshold -> {
                        val factor = ((pointerY - bottomEdgeThreshold) / edgeZonePx).coerceIn(0.15f, 1f)
                        maxScrollStepPx * factor
                    }
                    else -> 0f
                }
                if (delta != 0f) {
                    val scrolled = lazyListState.scrollBy(delta * frameStep)
                    if (lifted === row && !row.settling) moveRow(row, scrolled)
                }
            }
        }
    }

    val dragModifier = if (orderEnabled) Modifier.pointerInput(Unit) {
        detectDragGesturesAfterLongPress(
            onDragStart = { offset ->
                val layoutInfo = lazyListState.layoutInfo
                val hit = layoutInfo.visibleItemsInfo.firstOrNull {
                    it.index in latestBoards.indices &&
                        subBoardRowContains(offset.y, layoutInfo.viewportStartOffset, it.offset, it.size)
                }
                if (hit != null && latestOnDragStart(hit.index)) {
                    lifted = SubBoardLift(hit.key, hit.index, offset.y)
                }
            },
            onDrag = { change, dragAmount ->
                val row = lifted?.takeUnless { it.settling } ?: return@detectDragGesturesAfterLongPress
                change.consume()
                row.pointerY = change.position.y
                moveRow(row, dragAmount.y)
            },
            onDragEnd = { drop(cancel = false) },
            onDragCancel = { drop(cancel = true) },
        )
    } else Modifier

    LazyColumn(
        state = lazyListState,
        modifier = Modifier.fillMaxSize().then(miuixPage?.scrollModifier ?: Modifier).then(dragModifier),
        contentPadding = if (miuixPage != null) miuixListPadding(miuixPage.padding, extraBottom = 24.dp) else PaddingValues(bottom = 16.dp),
        userScrollEnabled = dragging == null,
    ) {
        itemsIndexed(boards, key = { _, b -> itemKey(b) }, contentType = { _, _ -> "sub_board_row" }) { index, board ->
            val row = lifted?.takeIf { it.key == itemKey(board) }
            val lift by animateFloatAsState(
                targetValue = if (row != null && !row.settling) 1f else 0f,
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 480f),
                label = "subBoardLift",
            )
            val movement = if (row == null) {
                Modifier.animateItem(fadeInSpec = null, placementSpec = spring(stiffness = 430f), fadeOutSpec = null)
            } else {
                Modifier.zIndex(1f).graphicsLayer {
                    translationY = row.translation
                    scaleX = 1f + 0.02f * lift
                    scaleY = scaleX
                }
            }
            val (checked, enabled) = switches[index]
            SubBoardRow(
                board = board, checked = checked, enabled = enabled, miuixStyle = miuixStyle,
                modifier = movement,
                onClick = { onBoardClick(board) },
                onToggleSubscription = { onToggleSubscription(board) },
            )
        }
        if (orderEnabled) {
            item(key = "sub_board_order_hint_footer", contentType = "order_hint") {
                val hintModifier = Modifier.fillMaxWidth().padding(horizontal = ClassicDimens.spaceXXL, vertical = ClassicDimens.spaceMD)
                if (miuixStyle) MiuixText("上下拖动以排序子板块", style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = hintModifier)
                else Text("上下拖动以排序子板块", style = ClassicTextStyles.subtitle, color = LocalClassicColors.current.textSecondary, modifier = hintModifier)
            }
        }
    }
}

@Composable
private fun SubBoardRow(
    board: SubBoard,
    checked: Boolean,
    enabled: Boolean,
    miuixStyle: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onToggleSubscription: () -> Unit,
) {
    val rowContent: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (miuixStyle) Modifier else Modifier.heightIn(min = 64.dp))
                .clickable(enabled = enabled, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = if (miuixStyle) 14.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                val name = board.name.orEmpty()
                val summary = board.description
                if (miuixStyle) {
                    MiuixText(name, style = MiuixTheme.textStyles.body1, color = if (enabled) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    if (!summary.isNullOrEmpty()) {
                        Spacer(Modifier.height(2.dp))
                        MiuixText(summary, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    }
                } else {
                    val classicColors = LocalClassicColors.current
                    Text(
                        text = name,
                        fontSize = 22.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (enabled) classicColors.textPrimary else classicColors.textDisabled,
                    )
                    if (!summary.isNullOrEmpty()) {
                        Spacer(Modifier.height(ClassicDimens.spaceXXS))
                        Text(
                            text = summary,
                            style = ClassicTextStyles.subtitle,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            color = classicColors.textSecondary,
                        )
                    }
                }
            }
            if (board.type >= 0) {
                Spacer(Modifier.width(12.dp))
                val onToggle: (Boolean) -> Unit = { target -> if (enabled && target != checked) onToggleSubscription() }
                val desc = Modifier.semantics { contentDescription = board.name.orEmpty() }
                if (miuixStyle) Switch(checked, onToggle, enabled = enabled, modifier = Modifier.sizeIn(minWidth = 49.dp, minHeight = 28.dp).then(desc))
                else ClassicSwitch(checked = checked, onCheckedChange = onToggle, enabled = enabled, modifier = desc)
            }
        }
    }
    if (miuixStyle) MiuixGroupCard(modifier = modifier.fillMaxWidth()) { rowContent() }
    else Box(modifier.fillMaxWidth().background(LocalClassicColors.current.windowBackground)) { rowContent() }
}
