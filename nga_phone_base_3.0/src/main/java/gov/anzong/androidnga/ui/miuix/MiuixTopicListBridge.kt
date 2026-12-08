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

    private val observer = object : RecyclerView.AdapterDataObserver() {
        override fun onChanged() = publish()
        override fun onItemRangeChanged(positionStart: Int, itemCount: Int) = publish()
        override fun onItemRangeInserted(positionStart: Int, itemCount: Int) = publish()
        override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) = publish()
        override fun onItemRangeMoved(fromPosition: Int, toPosition: Int, itemCount: Int) = publish()
    }

    fun wrap(classicView: View): View = miuixTopicListView(
        classicView = classicView,
        activity = fragment.requireActivity(),
        state = state,
        callbacks = MiuixTopicListCallbacks(
            onRefresh = { if (host.isMiuixRefreshEnabled()) host.onMiuixRefresh() else setRefreshing(false) },
            onLoadNextPage = host::onMiuixLoadNextPage,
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
        ),
    )

    fun attach(adapter: BaseAppendableAdapter<*, *>) {
        this.adapter?.unregisterAdapterDataObserver(observer)
        this.adapter = adapter
        adapter.registerAdapterDataObserver(observer)
        publish()
    }

    fun isRefreshing(): Boolean = state.refreshing

    fun setRefreshing(refreshing: Boolean) {
        state.refreshing = refreshing
        // Other host lists still use their existing refreshing=false completion contract.
        // Only an explicit board replacement must wait for its own data/error receipt.
        if (!refreshing && !awaitingBoardReceipt) state.initialLoading = false
        // Rows did not change; only the paging flag may have.
        adapter?.let { state.hasNextPage = it.hasNextPage() }
    }

    /** Keep source replacement distinct from a user's pull-to-refresh gesture. */
    fun beginBoardSwitch() {
        if (detached) return
        awaitingBoardReceipt = true
        state.initialLoading = true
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
        publish()
    }

    /** Rows already built for adapter items, so unchanged rows keep their instance. */
    private val rowCache = MiuixTopicRows.RowCache()

    private fun publish() {
        val adapter = adapter ?: return
        @Suppress("UNCHECKED_CAST")
        val items = (0 until adapter.itemCount).map { adapter.getItem(it) as ThreadPageInfo }
        val rows = rowCache.rows(items, replyResults)
        // Same row instances in the same order: nothing to recompose.
        if (rows.size != state.rows.size || rows.indices.any { rows[it] !== state.rows[it] }) {
            state.rows = rows
        }
        state.hasNextPage = adapter.hasNextPage()
    }
}
