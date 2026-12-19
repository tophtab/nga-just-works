package sp.phone.ui.fragment

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch as M3Switch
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
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.justwen.androidnga.base.router.AppRouter
import com.justwen.androidnga.ui.compose.miuix.MiuixFragment
import com.justwen.androidnga.ui.compose.miuix.MiuixGroupCard
import com.justwen.androidnga.ui.compose.miuix.MiuixNavIcon
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.MiuixPageContent
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.isMiuixHost
import com.justwen.androidnga.ui.compose.miuix.miuixListPadding
import com.justwen.androidnga.ui.compose.theme.AppM3Theme
import gov.anzong.androidnga.arouter.ARouterConstants
import gov.anzong.androidnga.http.OnHttpCallBack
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

/**
 * Created by Justwen on 2018/1/27.
 */
class BoardSubListFragment : BaseRxFragment(), MiuixFragment, SubBoardSubscriptionOperations.Observer {

    private val mOrderStore: SubBoardOrderStore = SubBoardOrderStore.getInstance()
    private var mOrderEnabled: Boolean = false
    private var mOrderScope: SubBoardOrderStore.Scope? = null
    private var mOrderSessionToken: String? = null
    private var mOrderDrag: SubBoardOrderResolver.Drag? = null
    private var mDragScope: SubBoardOrderStore.Scope? = null
    private var mDragSessionToken: String? = null
    private var mDragInitialKeys: List<String>? = null
    private var mOrderSaved: Boolean = false
    private var mSubscriptionSaved: Boolean = false

    private lateinit var mSubscriptionSession: SubBoardSubscriptionOperations.Session
    private var mBoardList: MutableList<SubBoard> = ArrayList()
    private lateinit var mSubscribeTask: SubscribeSubBoardTask
    private val mSubscriptionState = SubBoardSubscriptionState()

    private var mPageTitle: String = ""
    private var uiBoards by mutableStateOf<List<SubBoard>>(emptyList())
    private var uiRevision by mutableIntStateOf(0)
    private var dragResetSignal by mutableIntStateOf(0)

    private val itemKeyIds = IdentityHashMap<SubBoard, Long>()
    private var nextItemKeyId = 1L

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        val bundle = arguments
        mPageTitle = String.format("%s - 子板块", bundle?.getString(ParamKey.KEY_TITLE).orEmpty())
        setTitle(mPageTitle)
        mSubscriptionSession = SubBoardSubscriptionOperations.session()
        mOrderEnabled = BoardSubTabs.isEnabled()
        mOrderScope = currentOrderScope()
        mOrderSessionToken = bundle?.getString(EXTRA_SUBSCRIPTION_SESSION)
            ?: mSubscriptionSession.resultToken()
        val rawBoards: List<SubBoard>? = bundle?.getParcelableArrayList(EXTRA_SUB_BOARDS)
        mBoardList = if (mOrderEnabled) {
            mOrderStore.project(mOrderScope, rawBoards)
        } else {
            rawBoards?.let { ArrayList(it) } ?: ArrayList()
        }
        val parentFid = bundle?.getInt(ParamKey.KEY_FID) ?: 0
        mSubscriptionState.attach(parentFid, mSubscriptionSession, mBoardList)
        SubBoardSubscriptionOperations.observe(mSubscriptionSession, parentFid, this)
        mSubscribeTask = SubscribeSubBoardTask()
        syncUiState()
        super.onCreate(savedInstanceState)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val miuixHost = isMiuixHost(activity)
        return ComposeView(inflater.context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val boards = uiBoards
                // Read uiRevision so subscription state updates recompose bound rows by model state.
                val revision = uiRevision
                val resetSignal = dragResetSignal
                if (miuixHost) {
                    NgaMiuixTheme {
                        MiuixPage(
                            title = mPageTitle,
                            navIcon = MiuixNavIcon.Back,
                            onNavigationClick = {
                                activity?.onBackPressedDispatcher?.onBackPressed()
                            },
                        ) { page ->
                            SubBoardListContent(
                                boards = boards,
                                revision = revision,
                                orderEnabled = mOrderEnabled,
                                miuixStyle = true,
                                miuixPage = page,
                                dragResetSignal = resetSignal,
                                itemKey = ::stableItemKey,
                                isChecked = { mSubscriptionState.checkedFor(it) },
                                isEnabled = { !mSubscriptionState.isPending(it) },
                                onBoardClick = ::onBoardClick,
                                onToggleSubscription = ::onToggleSubscription,
                                onDragStart = ::startOrderDrag,
                                onDragMove = ::moveOrderDrag,
                                onDragEnd = ::finishOrderDrag,
                                onDragCancel = ::cancelOrderDrag,
                            )
                        }
                    }
                } else {
                    AppM3Theme {
                        Surface(
                            modifier = Modifier.fillMaxSize(),
                            color = MaterialTheme.colorScheme.background,
                        ) {
                            SubBoardListContent(
                                boards = boards,
                                revision = revision,
                                orderEnabled = mOrderEnabled,
                                miuixStyle = false,
                                miuixPage = null,
                                dragResetSignal = resetSignal,
                                itemKey = ::stableItemKey,
                                isChecked = { mSubscriptionState.checkedFor(it) },
                                isEnabled = { !mSubscriptionState.isPending(it) },
                                onBoardClick = ::onBoardClick,
                                onToggleSubscription = ::onToggleSubscription,
                                onDragStart = ::startOrderDrag,
                                onDragMove = ::moveOrderDrag,
                                onDragEnd = ::finishOrderDrag,
                                onDragCancel = ::cancelOrderDrag,
                            )
                        }
                    }
                }
            }
        }
    }

    private fun stableItemKey(board: SubBoard): Long {
        return itemKeyIds.getOrPut(board) { nextItemKeyId++ }
    }

    private fun syncUiState() {
        uiBoards = ArrayList(mBoardList)
        uiRevision++
    }

    private fun currentOrderScope(): SubBoardOrderStore.Scope {
        val args = arguments
        return SubBoardOrderStore.Scope(
            UserManagerImpl.getInstance().userId,
            args?.getInt(ParamKey.KEY_FID) ?: 0,
            args?.getInt(ParamKey.KEY_STID) ?: 0,
        )
    }

    private fun isOrderScopeCurrent(): Boolean {
        return SubBoardSubscriptionOperations.isCurrent(mSubscriptionSession) &&
            mOrderStore.matches(mOrderScope, mOrderSessionToken, currentOrderScope())
    }

    private fun isDragCurrent(): Boolean {
        val drag = mOrderDrag
        return drag != null &&
            drag.isCurrent(mBoardList) &&
            isOrderScopeCurrent() &&
            mOrderStore.matches(mDragScope, mDragSessionToken, currentOrderScope())
    }

    private fun startOrderDrag(index: Int): Boolean {
        cancelOrderDrag()
        if (!mOrderEnabled || !isOrderScopeCurrent() || index < 0 || index >= mBoardList.size) {
            return false
        }
        val board = mBoardList[index]
        if (mSubscriptionState.isPending(board)) {
            return false
        }
        mOrderDrag = SubBoardOrderResolver.Drag(mBoardList)
        mDragScope = mOrderScope
        mDragSessionToken = mOrderSessionToken
        mDragInitialKeys = SubBoardOrderResolver.keys(mBoardList)
        return true
    }

    private fun moveOrderDrag(from: Int, to: Int): Boolean {
        val drag = mOrderDrag
        if (drag == null || !isDragCurrent()) {
            cancelOrderDrag()
            return false
        }
        if (from < 0 || to < 0 || from >= mBoardList.size || to >= mBoardList.size) {
            return false
        }
        if (!drag.move(mBoardList, from, to)) {
            return false
        }
        // Projection and UI sync only; drop is the sole persistence boundary.
        syncUiState()
        return true
    }

    private fun finishOrderDrag() {
        val drag = mOrderDrag
        if (drag == null || !isDragCurrent()) {
            cancelOrderDrag()
            return
        }
        if (!drag.changed(mBoardList)) {
            drag.finish()
            clearDragOwner()
            return
        }
        // Retire ownership before notifying observers or publishing, so repeated completion is inert.
        val scope = mDragScope
        val token = mDragSessionToken
        clearDragOwner()
        if (mOrderStore.save(scope, token, currentOrderScope(), mBoardList)) {
            drag.finish()
            mOrderSaved = true
            publishSavedResult()
        } else {
            if (drag.cancel(mBoardList)) {
                syncUiState()
            }
        }
    }

    private fun clearDragOwner() {
        mOrderDrag = null
        mDragScope = null
        mDragSessionToken = null
        mDragInitialKeys = null
        dragResetSignal++
    }

    private fun cancelOrderDrag() {
        val drag = mOrderDrag
        clearDragOwner()
        if (drag != null && drag.cancel(mBoardList)) {
            syncUiState()
        }
    }

    /** Fresh metadata/list replacement cannot commit or resurrect a previous drag generation. */
    fun resetData(currentMetadata: List<SubBoard>?) {
        cancelOrderDrag()
        mBoardList = if (mOrderEnabled) {
            mOrderStore.project(currentOrderScope(), currentMetadata)
        } else {
            currentMetadata?.let { ArrayList(it) } ?: ArrayList()
        }
        syncUiState()
        // Deliberately do not attach/setData in the subscription registry: confirmed operations win.
    }

    private fun onBoardClick(board: SubBoard) {
        if (mSubscriptionState.isPending(board)) {
            return
        }
        AppRouter
            .build(ARouterConstants.ACTIVITY_TOPIC_LIST)
            .withString(ParamKey.KEY_TITLE, board.name)
            .withInt(ParamKey.KEY_FID, board.fid)
            .withInt(ParamKey.KEY_STID, board.stid)
            .navigation(context)
    }

    private fun onToggleSubscription(board: SubBoard) {
        if (mSubscriptionState.isPending(board)) {
            return
        }
        val change = mSubscriptionState.begin(board) ?: return
        notifyBoardChanged(board)
        val callBack: OnHttpCallBack<String> = mSubscriptionState.callbackFor(board, change)
        mSubscribeTask.setSubscribed(board, change.isTargetChecked(), callBack)
    }

    override fun onSubscriptionsChanged(saved: Boolean) {
        val currentActivity = activity
        if (currentActivity == null || currentActivity.isFinishing || currentActivity.isDestroyed) {
            return
        }
        if (!mSubscriptionState.isCurrent()) {
            cancelOrderDrag()
            currentActivity.setResult(Activity.RESULT_CANCELED)
        } else {
            mSubscriptionState.project(mBoardList)
            if (saved) {
                mSubscriptionSaved = true
                publishSavedResult()
            }
        }
        for (board in mBoardList) {
            notifyBoardChanged(board)
        }
    }

    private fun publishSavedResult() {
        val currentActivity = activity
        if (currentActivity == null ||
            currentActivity.isFinishing ||
            currentActivity.isDestroyed ||
            !mSubscriptionState.isCurrent()
        ) {
            return
        }
        val args = arguments ?: return
        val result = Intent()
        val parent = args.getInt(ParamKey.KEY_FID)
        result.putExtra(ParamKey.KEY_FID, parent)
        result.putExtra(ParamKey.KEY_STID, args.getInt(ParamKey.KEY_STID))
        result.putExtra(EXTRA_SUBSCRIPTION_SESSION, mSubscriptionSession.resultToken())
        result.putExtra(EXTRA_ORDER_CHANGED, mOrderSaved)
        result.putExtra(EXTRA_SUBSCRIPTION_CHANGED, mSubscriptionSaved)
        // A concurrent subscription completion must not publish an uncommitted drag order.
        var committedOrder: List<SubBoard> = if (mOrderDrag == null) {
            mBoardList
        } else {
            SubBoardOrderResolver.project(mBoardList, mDragInitialKeys)
        }
        if (mOrderEnabled) {
            committedOrder = mOrderStore.project(mOrderScope, committedOrder)
        }
        // Cloned confirmed values cannot change when another row has a pending target.
        result.putParcelableArrayListExtra(
            EXTRA_SUB_BOARDS,
            SubBoardSubscriptionOperations.snapshot(mSubscriptionSession, parent, committedOrder, false),
        )
        currentActivity.setResult(Activity.RESULT_OK, result)
    }

    override fun onBackPressed(): Boolean = false

    private fun notifyBoardChanged(board: SubBoard) {
        if (mBoardList.any { it === board }) {
            uiRevision++
        }
    }

    override fun onPause() {
        // Leaving/rotation is a cancellation boundary, never an implicit drop/save.
        cancelOrderDrag()
        super.onPause()
    }

    override fun onDestroyView() {
        cancelOrderDrag()
        super.onDestroyView()
    }

    override fun onDestroy() {
        SubBoardSubscriptionOperations.unobserve(this)
        super.onDestroy()
    }

    override fun onDetach() {
        SubBoardSubscriptionOperations.unobserve(this)
        // Retire only UI observation; the one-shot write is neither canceled nor replayed.
        super.onDetach()
    }

    companion object {
        const val EXTRA_SUB_BOARDS = "subBoard"
        const val EXTRA_SUBSCRIPTION_SESSION = "subBoardSession"
        const val EXTRA_ORDER_CHANGED = "subBoardOrderChanged"
        const val EXTRA_SUBSCRIPTION_CHANGED = "subBoardSubscriptionChanged"

        private const val ORDER_HINT_KEY = "sub_board_order_hint_footer"
        private const val ORDER_HINT_TEXT = "上下拖动以排序子板块"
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
    // Keep revision referenced so Compose invalidates row states whenever model operations complete.
    @Suppress("UNUSED_VARIABLE")
    val stateRevision = revision

    val lazyListState = rememberLazyListState()
    var draggingIndex by remember { mutableIntStateOf(-1) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(dragResetSignal) {
        draggingIndex = -1
        dragOffsetY = 0f
    }

    val latestBoards by rememberUpdatedState(boards)
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnDragMove by rememberUpdatedState(onDragMove)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)
    val latestOnDragCancel by rememberUpdatedState(onDragCancel)

    val dragModifier = if (orderEnabled) {
        Modifier.pointerInput(Unit) {
            detectDragGesturesAfterLongPress(
                onDragStart = { offset ->
                    val layoutInfo = lazyListState.layoutInfo
                    val contentY = offset.y + layoutInfo.viewportStartOffset
                    val hit = layoutInfo.visibleItemsInfo.firstOrNull { item ->
                        item.index in 0 until latestBoards.size &&
                            contentY >= item.offset &&
                            contentY <= item.offset + item.size
                    }
                    if (hit != null && latestOnDragStart(hit.index)) {
                        draggingIndex = hit.index
                        dragOffsetY = 0f
                    }
                },
                onDrag = { change, dragAmount ->
                    if (draggingIndex >= 0) {
                        change.consume()
                        dragOffsetY += dragAmount.y
                        val layoutInfo = lazyListState.layoutInfo
                        val currentItem = layoutInfo.visibleItemsInfo.firstOrNull {
                            it.index == draggingIndex
                        }
                        if (currentItem != null) {
                            val draggedCenter =
                                currentItem.offset + dragOffsetY + currentItem.size / 2f
                            val targetItem = layoutInfo.visibleItemsInfo.firstOrNull { item ->
                                item.index != draggingIndex &&
                                    item.index in 0 until latestBoards.size &&
                                    draggedCenter >= item.offset &&
                                    draggedCenter <= item.offset + item.size
                            }
                            if (targetItem != null &&
                                latestOnDragMove(draggingIndex, targetItem.index)
                            ) {
                                dragOffsetY += (currentItem.offset - targetItem.offset)
                                draggingIndex = targetItem.index
                            }
                        }
                    }
                },
                onDragEnd = {
                    if (draggingIndex >= 0) {
                        draggingIndex = -1
                        dragOffsetY = 0f
                        latestOnDragEnd()
                    }
                },
                onDragCancel = {
                    if (draggingIndex >= 0) {
                        draggingIndex = -1
                        dragOffsetY = 0f
                        latestOnDragCancel()
                    }
                },
            )
        }
    } else {
        Modifier
    }

    val listModifier = if (miuixPage != null) {
        Modifier
            .fillMaxSize()
            .then(miuixPage.scrollModifier)
            .then(dragModifier)
    } else {
        Modifier
            .fillMaxSize()
            .then(dragModifier)
    }

    val contentPadding = if (miuixPage != null) {
        miuixListPadding(miuixPage.padding, extraBottom = 24.dp)
    } else {
        PaddingValues(bottom = 16.dp)
    }

    LazyColumn(
        state = lazyListState,
        modifier = listModifier,
        contentPadding = contentPadding,
        userScrollEnabled = draggingIndex < 0,
    ) {
        itemsIndexed(
            items = boards,
            key = { _, board -> itemKey(board) },
            contentType = { _, _ -> "sub_board_row" },
        ) { index, board ->
            val checked = isChecked(board)
            val enabled = isEnabled(board)
            val isDragging = index == draggingIndex
            val rowDragModifier = Modifier
                .zIndex(if (isDragging) 1f else 0f)
                .graphicsLayer {
                    translationY = if (isDragging) dragOffsetY else 0f
                    if (isDragging) {
                        scaleX = 1.02f
                        scaleY = 1.02f
                    }
                }
            if (miuixStyle) {
                MiuixSubBoardRow(
                    board = board,
                    checked = checked,
                    enabled = enabled,
                    modifier = rowDragModifier,
                    onClick = { onBoardClick(board) },
                    onToggleSubscription = { onToggleSubscription(board) },
                )
            } else {
                ClassicSubBoardRow(
                    board = board,
                    checked = checked,
                    enabled = enabled,
                    modifier = rowDragModifier,
                    onClick = { onBoardClick(board) },
                    onToggleSubscription = { onToggleSubscription(board) },
                )
            }
        }
        // Uninteractive order hint footer rendered outside board rows only when ordering is enabled.
        if (orderEnabled) {
            item(key = "sub_board_order_hint_footer", contentType = "order_hint") {
                if (miuixStyle) {
                    MiuixText(
                        text = "上下拖动以排序子板块",
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 12.dp),
                    )
                } else {
                    Text(
                        text = "上下拖动以排序子板块",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MiuixSubBoardRow(
    board: SubBoard,
    checked: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onToggleSubscription: () -> Unit,
) {
    MiuixGroupCard(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                MiuixText(
                    text = board.name.orEmpty(),
                    style = MiuixTheme.textStyles.body1,
                    color = if (enabled) {
                        MiuixTheme.colorScheme.onSurface
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    },
                )
                val summary = board.description
                if (!summary.isNullOrEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    MiuixText(
                        text = summary,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            if (board.type >= 0) {
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = checked,
                    enabled = enabled,
                    modifier = Modifier
                        .sizeIn(minWidth = 49.dp, minHeight = 28.dp)
                        .semantics { contentDescription = board.name.orEmpty() },
                    onCheckedChange = { target ->
                        if (enabled && target != checked) {
                            onToggleSubscription()
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun ClassicSubBoardRow(
    board: SubBoard,
    checked: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onToggleSubscription: () -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = board.name.orEmpty(),
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (enabled) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                val summary = board.description
                if (!summary.isNullOrEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (board.type >= 0) {
                Spacer(modifier = Modifier.width(12.dp))
                M3Switch(
                    checked = checked,
                    enabled = enabled,
                    modifier = Modifier.semantics { contentDescription = board.name.orEmpty() },
                    onCheckedChange = { target ->
                        if (enabled && target != checked) {
                            onToggleSubscription()
                        }
                    },
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}
