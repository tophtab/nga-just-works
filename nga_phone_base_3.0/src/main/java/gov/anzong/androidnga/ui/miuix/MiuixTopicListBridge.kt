package gov.anzong.androidnga.ui.miuix

import android.view.View
import androidx.compose.runtime.snapshots.Snapshot
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.RecyclerView
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.ui.adapter.BaseAppendableAdapter
import sp.phone.ui.fragment.BoardSubTabs

/**
 * Connects a classic topic-list fragment ([host]) to its Miuix page.
 *
 * The fragment's adapter stays the single owner of the list data (paging, appends, removals,
 * de-duplication); this bridge observes it and republishes a snapshot to the Miuix page, and
 * forwards Miuix gestures to the fragment methods the classic views call.
 */
class MiuixTopicListBridge(
    private val fragment: Fragment,
    private val host: MiuixTopicListHost,
    private val replyResults: Boolean,
) {
    private val state = MiuixTopicListState().apply {
        titleSizeSp = MiuixTopicRows.titleSize()
        emptyText = "暂无内容"
    }

    private var adapter: BaseAppendableAdapter<*, *>? = null
    private var detached = false
    private var awaitingBoardReceipt = false

    private val rowCache = MiuixTopicRows.RowCache(replyResults)
    private var publishedItems = 0

    private val observer = object : RecyclerView.AdapterDataObserver() {
        override fun onChanged() = publish()
        override fun onItemRangeChanged(positionStart: Int, itemCount: Int) = publish()
        override fun onItemRangeInserted(positionStart: Int, itemCount: Int) = publishInsertion(positionStart, itemCount)
        override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) = publish(reuseRows = true)
        override fun onItemRangeMoved(fromPosition: Int, toPosition: Int, itemCount: Int) = publish(reuseRows = true)
    }

    fun wrap(classicView: View): View = miuixTopicListView(
        classicView = classicView,
        activity = fragment.requireActivity(),
        state = state,
        callbacks = MiuixTopicListCallbacks(
            onRefresh = {
                if (!detached && state.canRefresh && host.isMiuixRefreshEnabled()) host.onMiuixRefresh()
            },
            onLoadNextPage = {
                if (!detached && state.canLoadNextPage && host.isMiuixRefreshEnabled()) host.onMiuixLoadNextPage()
            },
            onClick = { host.onMiuixItemClick(MiuixTopicRows.info(it)) },
            deleteConfirmText = { host.miuixDeleteConfirmText(MiuixTopicRows.info(it)) },
            onDelete = { host.onMiuixDelete(MiuixTopicRows.info(it)) },
            onTitleClick = host::onMiuixTitleClick,
            fab = host.miuixFabAction()?.let { action -> { action.run() } },
            onScroll = { consumedY, userInput, atTop ->
                if (!detached) host.onMiuixFabScroll(consumedY, userInput, atTop)
            },
            onBoardTabSelected = { ownerToken, key ->
                if (!detached) host.onMiuixBoardTabSelected(ownerToken, key)
            },
            onRetry = {
                if (!detached && state.canRetry && host.isMiuixRefreshEnabled()) host.onMiuixRetry()
            },
        ),
    )

    fun attach(adapter: BaseAppendableAdapter<*, *>) {
        this.adapter?.unregisterAdapterDataObserver(observer)
        this.adapter = adapter
        adapter.registerAdapterDataObserver(observer)
        publish()
    }

    fun isRefreshing(): Boolean = state.refreshing

    /** Actual removal hosts supply the same labels used by their classic confirmation. */
    fun setRemovalLabels(title: String, actionText: String) {
        if (detached) return
        Snapshot.withMutableSnapshot {
            state.removalTitle = title
            state.removalActionText = actionText
        }
    }

    fun setRefreshing(refreshing: Boolean) {
        if (detached) return
        state.refreshing = refreshing
        if (refreshing) state.failedPage = 0
        // Other host lists still use their existing refreshing=false completion contract.
        // Only an explicit board replacement must wait for its own data/error receipt.
        if (!refreshing && !awaitingBoardReceipt) state.initialLoading = false
        // A duplicate-only page emits no adapter insertion notification.
        syncCapabilities()
    }

    /** A failure is a receipt, not an empty success, and never discards the existing rows. */
    fun setLoadError(page: Int) {
        if (detached) return
        require(page >= 0)
        state.failedPage = page
        if (page > 0) {
            awaitingBoardReceipt = false
            state.initialLoading = false
            state.refreshing = false
            state.appending = false
        }
    }

    fun setAppending(appending: Boolean) {
        if (detached) return
        state.appending = appending
        if (appending) state.failedPage = 0
    }

    /** An empty label clears the local-source override when returning to a network list. */
    fun setLocalEmptyText(text: String) {
        if (detached) return
        state.localEmptyText = text.takeIf { it.isNotBlank() }
    }

    /** Keep source replacement distinct from a user's pull-to-refresh gesture. */
    fun beginBoardSwitch() {
        if (detached) return
        awaitingBoardReceipt = true
        state.initialLoading = true
        state.failedPage = 0
        state.appending = false
    }

    /** Publishes only the existing fragment's board projection; never loads another source. */
    @JvmOverloads
    fun setBoardTabs(tabs: List<BoardSubTabs.Tab>, selectedKey: String, ownerToken: String = "") {
        if (detached) return
        Snapshot.withMutableSnapshot {
            state.boardTabs = tabs.toList()
            state.boardSelectedKey = selectedKey
            state.boardOwnerToken = ownerToken
        }
    }

    fun scrollToTop() = state.requestScrollToTop()

    fun setFabVisible(visible: Boolean) {
        if (state.fabVisible != visible) state.fabVisible = visible
    }

    fun detach() {
        detached = true
        adapter?.unregisterAdapterDataObserver(observer)
        adapter = null
    }

    /** A real first-page receipt/failure, or a local source complete on attach. */
    fun markLoaded() {
        if (detached) return
        awaitingBoardReceipt = false
        state.initialLoading = false
        state.refreshing = false
        state.appending = false
        syncCapabilities()
    }

    private fun publishInsertion(start: Int, count: Int) {
        val adapter = adapter ?: return
        if (count <= 0) return
        if (start != publishedItems || adapter.itemCount - start != count) {
            publish(reuseRows = true)
            return
        }
        val added = (start until adapter.itemCount).map { adapter.getItem(it) as ThreadPageInfo }
        state.appendRows(rowCache.append(added))
        publishedItems = adapter.itemCount
        syncCapabilities()
    }

    private fun publish(reuseRows: Boolean = false) {
        val adapter = adapter ?: return
        val items = (0 until adapter.itemCount).map { adapter.getItem(it) as ThreadPageInfo }
        state.rows = rowCache.rebuild(items, reuseRows)
        publishedItems = items.size
        syncCapabilities()
    }

    private fun syncCapabilities() {
        val adapter = adapter ?: return
        state.hasNextPage = adapter.hasNextPage()
        state.nextPage = adapter.nextPage
        state.refreshEnabled = host.isMiuixRefreshEnabled()
    }
}
