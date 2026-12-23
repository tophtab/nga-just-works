package sp.phone.ui.fragment

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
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
import kotlinx.coroutines.delay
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

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        val bundle = arguments
        pageTitle = "${bundle?.getString(ParamKey.KEY_TITLE).orEmpty()} - 子板块"
        setTitle(pageTitle)
        subscriptionSession = SubBoardSubscriptionOperations.session()
        orderEnabled = BoardSubTabs.isEnabled()
        orderScope = currentOrderScope()
        orderSessionToken = bundle?.getString(EXTRA_SUBSCRIPTION_SESSION) ?: subscriptionSession.resultToken()
        val rawBoards: List<SubBoard>? = bundle?.getParcelableArrayList(EXTRA_SUB_BOARDS)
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
        cancelOrderDrag()
        if (!orderEnabled || !isOrderScopeCurrent() || index !in boardList.indices || subscriptionState.isPending(boardList[index])) return false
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
        orderDrag = null; dragScope = null; dragSessionToken = null; dragInitialKeys = null; dragResetSignal++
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
        subscribeTask.setSubscribed(board, change.isTargetChecked(), subscriptionState.callbackFor(board, change))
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

@Composable
private fun SubBoardListContent(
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
    @Suppress("UNUSED_VARIABLE")
    val stateRevision = revision
    val lazyListState = rememberLazyListState()
    val density = LocalDensity.current
    val edgeZonePx = remember(density) { with(density) { 72.dp.toPx() } }
    val maxScrollStepPx = remember(density) { with(density) { 14.dp.toPx() } }
    var draggingIndex by remember { mutableIntStateOf(-1) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var dragPointerY by remember { mutableFloatStateOf(-1f) }
    LaunchedEffect(dragResetSignal) { draggingIndex = -1; dragOffsetY = 0f; dragPointerY = -1f }

    val latestBoards by rememberUpdatedState(boards)
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnDragMove by rememberUpdatedState(onDragMove)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)
    val latestOnDragCancel by rememberUpdatedState(onDragCancel)

    fun trySwapDraggedItem() {
        val visible = lazyListState.layoutInfo.visibleItemsInfo
        val currentItem = visible.firstOrNull { it.index == draggingIndex } ?: return
        val center = currentItem.offset + dragOffsetY + currentItem.size / 2f
        val target = visible.firstOrNull {
            it.index != draggingIndex && it.index in latestBoards.indices && center in it.offset.toFloat()..(it.offset + it.size).toFloat()
        }
        if (target != null && latestOnDragMove(draggingIndex, target.index)) {
            dragOffsetY += (currentItem.offset - target.offset)
            draggingIndex = target.index
        }
    }

    LaunchedEffect(draggingIndex >= 0) {
        while (draggingIndex >= 0) {
            val pointerY = dragPointerY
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
                    val scrolled = lazyListState.scrollBy(delta)
                    if (scrolled != 0f) {
                        dragOffsetY += scrolled
                        trySwapDraggedItem()
                    }
                }
            }
            delay(16L)
        }
    }

    val dragModifier = if (orderEnabled) Modifier.pointerInput(Unit) {
        detectDragGesturesAfterLongPress(
            onDragStart = { offset ->
                val layoutInfo = lazyListState.layoutInfo
                val contentY = offset.y + layoutInfo.viewportStartOffset
                val hit = layoutInfo.visibleItemsInfo.firstOrNull {
                    it.index in latestBoards.indices && contentY in it.offset.toFloat()..(it.offset + it.size).toFloat()
                }
                if (hit != null && latestOnDragStart(hit.index)) {
                    draggingIndex = hit.index
                    dragOffsetY = 0f
                    dragPointerY = offset.y
                }
            },
            onDrag = { change, dragAmount ->
                if (draggingIndex < 0) return@detectDragGesturesAfterLongPress
                change.consume()
                dragPointerY = change.position.y
                dragOffsetY += dragAmount.y
                trySwapDraggedItem()
            },
            onDragEnd = {
                if (draggingIndex >= 0) {
                    draggingIndex = -1; dragOffsetY = 0f; dragPointerY = -1f
                    latestOnDragEnd()
                }
            },
            onDragCancel = {
                if (draggingIndex >= 0) {
                    draggingIndex = -1; dragOffsetY = 0f; dragPointerY = -1f
                    latestOnDragCancel()
                }
            },
        )
    } else Modifier

    LazyColumn(
        state = lazyListState,
        modifier = Modifier.fillMaxSize().then(miuixPage?.scrollModifier ?: Modifier).then(dragModifier),
        contentPadding = if (miuixPage != null) miuixListPadding(miuixPage.padding, extraBottom = 24.dp) else PaddingValues(bottom = 16.dp),
        userScrollEnabled = draggingIndex < 0,
    ) {
        itemsIndexed(boards, key = { _, b -> itemKey(b) }, contentType = { _, _ -> "sub_board_row" }) { index, board ->
            val isDragging = index == draggingIndex
            SubBoardRow(
                board = board, checked = isChecked(board), enabled = isEnabled(board), miuixStyle = miuixStyle,
                modifier = Modifier.zIndex(if (isDragging) 1f else 0f).graphicsLayer {
                    translationY = if (isDragging) dragOffsetY else 0f
                    if (isDragging) { scaleX = 1.02f; scaleY = 1.02f }
                },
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
