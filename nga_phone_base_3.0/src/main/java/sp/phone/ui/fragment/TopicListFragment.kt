package sp.phone.ui.fragment

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import com.justwen.androidnga.base.router.AppRouter
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.LauncherSubActivity
import gov.anzong.androidnga.activity.TopicListActivity
import gov.anzong.androidnga.activity.compose.board.ForumBoardViewModel
import gov.anzong.androidnga.arouter.ARouterConstants
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.base.util.ToastUtils
import gov.anzong.androidnga.ui.topic.TopicListUiState
import sp.phone.common.UserManagerImpl
import sp.phone.mvp.model.entity.SubBoard
import sp.phone.param.ParamKey
import sp.phone.param.TopicListParam
import sp.phone.task.SubBoardOrderStore
import sp.phone.task.SubBoardSubscriptionOperations
import sp.phone.task.SubBoardSubscriptionState
import sp.phone.task.SubscribeSubBoardTask
import sp.phone.util.ARouterUtils
import sp.phone.util.ActivityUtils
import java.util.UUID

/**
 * Created by Justwen on 2017/11/19.
 */
open class TopicListFragment :
    TopicSearchFragment(),
    SubBoardSubscriptionOperations.Observer,
    SubBoardOrderStore.Observer {

    private var mSubscriptionSession: SubBoardSubscriptionOperations.Session? = null
    private val mToolbarSubscription = SubBoardSubscriptionState()
    private var mBoardTabsEnabled = false
    private var mBoardHomeParam: TopicListParam? = null
    private var mBoardHomeSubs = ArrayList<SubBoard>()
    private var mCurrentSubBoards = ArrayList<SubBoard>()
    private var mBoardTabs: List<BoardSubTabs.Tab> = emptyList()
    private var mOptionMenu: Menu? = null

    private var wasPage1InFlight = false
    private var hasSyncedCurrentSourcePage1 = false

    override fun onCreate(savedInstanceState: Bundle?) {
        mBoardTabsEnabled = BoardSubTabs.isEnabled()
        if (savedInstanceState != null) {
            @Suppress("DEPRECATION")
            mBoardHomeParam = savedInstanceState.getParcelable(STATE_HOME)
            @Suppress("DEPRECATION")
            val saved: ArrayList<SubBoard>? = savedInstanceState.getParcelableArrayList(STATE_SUBS)
            val sameOwner = PROCESS_TOKEN == savedInstanceState.getString(STATE_PROCESS) &&
                SubBoardSubscriptionOperations.session().resultToken() == savedInstanceState.getString(STATE_SESSION)
            if (saved != null && sameOwner) {
                mBoardHomeSubs = saved
            } else if (mBoardHomeParam != null) {
                // A process-local account epoch cannot authorize another process's cached subscriptions.
                arguments?.putParcelable(ParamKey.KEY_PARAM, mBoardHomeParam!!.clone() as TopicListParam)
            }
        }
        super.onCreate(savedInstanceState)
        if (mBoardHomeParam == null && mRequestParam != null) {
            mBoardHomeParam = mRequestParam!!.clone() as TopicListParam
        }
        (activity as? TopicListActivity)?.setBoardRequest(mRequestParam)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putParcelable(STATE_HOME, mBoardHomeParam)
        outState.putParcelableArrayList(STATE_SUBS, mBoardHomeSubs)
        outState.putString(STATE_SESSION, mSubscriptionSession?.resultToken().orEmpty())
        outState.putString(STATE_PROCESS, PROCESS_TOKEN)
    }

    override fun setTitle() {
        val title = mRequestParam?.title
        if (title != null) {
            updateChromeTitle(title)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        projectSubBoardConfirmation()
        rebuildBoardTabs()
    }

    override fun onUiStateUpdated(state: TopicListUiState) {
        if (state.isInitialLoading || state.isRefreshing) {
            wasPage1InFlight = true
            return
        }
        if (state.failedPage != 0) {
            wasPage1InFlight = false
            return
        }
        if (state.nextPage < 2) {
            return
        }
        if (!wasPage1InFlight && hasSyncedCurrentSourcePage1) {
            return
        }
        val param = mRequestParam ?: return
        val vmParam = viewModel.requestParam
        if (vmParam != null && BoardSubTabs.routeKey(vmParam) != BoardSubTabs.routeKey(param)) {
            return
        }

        wasPage1InFlight = false
        hasSyncedCurrentSourcePage1 = true

        mCurrentSubBoards = ArrayList(state.subBoards)
        if (param.title == null && !state.boardName.isNullOrEmpty()) {
            param.title = state.boardName
            updateChromeTitle(state.boardName)
        }
        val homeParam = mBoardHomeParam
        if (homeParam != null && BoardSubTabs.routeKey(homeParam) == BoardSubTabs.routeKey(param)) {
            mBoardHomeParam = param.clone() as TopicListParam
            mBoardHomeSubs = ArrayList(state.subBoards)
        }
        projectSubBoardConfirmation()
        rebuildBoardTabs()
        activity?.invalidateOptionsMenu()
    }

    override fun onRefreshRequested() {
        if (!isRefreshEnabled() || viewModel.uiState.value.isPageLoading) return
        mRequestParam?.let { viewModel.loadPage(1, it) }
    }

    override fun onFabClick(): (() -> Unit)? = { startPostActivity() }

    private fun projectSubBoardConfirmation() {
        if (!SubBoardSubscriptionOperations.isCurrent(mSubscriptionSession)) {
            if (mSubscriptionSession != null) {
                mBoardHomeSubs.clear()
            }
            val session = SubBoardSubscriptionOperations.session()
            mSubscriptionSession = session
            SubBoardSubscriptionOperations.observe(session, subBoardParentFid(), this)
        }
        val session = mSubscriptionSession ?: return
        mRequestParam?.let { param ->
            SubBoardSubscriptionOperations.projectConfirmed(session, param.fid, mCurrentSubBoards)
        }
        mBoardHomeParam?.let { homeParam ->
            SubBoardSubscriptionOperations.projectConfirmed(session, homeParam.fid, mBoardHomeSubs)
        }
        mToolbarSubscription.attach(subBoardParentFid(), session, mBoardHomeSubs)
        if (mBoardTabsEnabled) {
            SubBoardOrderStore.getInstance().observe(orderScope(), session.resultToken(), this)
        }
    }

    override fun onSubscriptionsChanged(saved: Boolean) {
        val activity = activity
        if (activity == null || activity.isFinishing || activity.isDestroyed) return
        projectSubBoardConfirmation()
        if (mBoardTabsEnabled) {
            rebuildBoardTabs()
            val homeParam = mBoardHomeParam
            val currentParam = mRequestParam
            if (homeParam != null &&
                currentParam != null &&
                mBoardTabs.none { it.key == BoardSubTabs.routeKey(currentParam) }
            ) {
                selectBoardTab(BoardSubTabs.routeKey(homeParam))
            }
        }
        activity.invalidateOptionsMenu()
    }

    private fun rebuildBoardTabs() {
        val homeParam = mBoardHomeParam
        if (homeParam == null || !mBoardTabsEnabled) {
            hideBoardTabs()
            return
        }
        mBoardHomeSubs = ArrayList(SubBoardOrderStore.getInstance().project(orderScope(), mBoardHomeSubs))
        mBoardTabs = BoardSubTabs.build(homeParam, mBoardHomeSubs)
        if (mBoardTabs.size <= 1) {
            publishBoardTabs(emptyList(), "", "")
            return
        }
        val selected = mRequestParam?.let(BoardSubTabs::routeKey).orEmpty()
        val ownerToken = mSubscriptionSession?.resultToken().orEmpty()
        publishBoardTabs(mBoardTabs, selected, ownerToken)
    }

    /** Original form: no header row, no tab routes; sub-boards stay behind the menu entry. */
    private fun hideBoardTabs() {
        mBoardTabs = emptyList()
        publishBoardTabs(emptyList(), "", "")
    }

    private fun publishBoardTabs(
        tabs: List<BoardSubTabs.Tab>,
        selectedKey: String,
        ownerToken: String,
    ) {
        val current = viewModel.uiState.value
        if (current.selectedTabKey == selectedKey &&
            current.boardOwnerToken == ownerToken &&
            sameTabs(current.subBoardTabs, tabs)
        ) {
            return
        }
        viewModel.updateSubBoardTabs(tabs, selectedKey, ownerToken)
    }

    override fun onBoardTabSelected(ownerToken: String, key: String) {
        val session = mSubscriptionSession
        if (!mBoardTabsEnabled ||
            session == null ||
            !SubBoardSubscriptionOperations.isCurrent(session) ||
            session.resultToken() != ownerToken ||
            view == null
        ) {
            return
        }
        selectBoardTab(key)
    }

    private fun selectBoardTab(key: String) {
        if (!mBoardTabsEnabled) return
        val activity = activity
        val homeParam = mBoardHomeParam
        val currentParam = mRequestParam
        if (activity == null ||
            activity.isFinishing ||
            activity.isDestroyed ||
            view == null ||
            homeParam == null ||
            currentParam == null
        ) {
            return
        }
        projectSubBoardConfirmation()
        val current = BoardSubTabs.build(homeParam, mBoardHomeSubs)
        val selected = current.firstOrNull { it.key == key }
        if (selected == null || key == BoardSubTabs.routeKey(currentParam)) return
        val nextParam = BoardSubTabs.request(homeParam, selected)
        mRequestParam = nextParam
        arguments?.putParcelable(ParamKey.KEY_PARAM, nextParam)
        if (activity is TopicListActivity) {
            activity.setBoardRequest(nextParam)
        }
        updateChromeTitle(nextParam.title.orEmpty())
        mCurrentSubBoards = ArrayList()
        hasSyncedCurrentSourcePage1 = false
        wasPage1InFlight = false
        resetFabScroll()
        viewModel.requestScrollToTop()
        rebuildBoardTabs()
        activity.invalidateOptionsMenu()
        viewModel.switchBoard(nextParam)
    }

    private fun orderScope(): SubBoardOrderStore.Scope = SubBoardOrderStore.Scope(
        UserManagerImpl.getInstance().userId,
        subBoardParentFid(),
        mBoardHomeParam?.stid ?: (mRequestParam?.stid ?: 0),
    )

    override fun onOrderChanged() {
        if (!mBoardTabsEnabled) return
        val activity = activity
        if (activity == null ||
            activity.isFinishing ||
            activity.isDestroyed ||
            !SubBoardSubscriptionOperations.isCurrent(mSubscriptionSession)
        ) {
            return
        }
        rebuildBoardTabs()
    }

    private fun selectedSubscription(): SubBoard? {
        val homeParam = mBoardHomeParam ?: return null
        val currentParam = mRequestParam ?: return null
        val selected = BoardSubTabs.routeKey(currentParam)
        if (BoardSubTabs.routeKey(homeParam) == selected) return null
        for (board in mBoardHomeSubs) {
            val route = if (board.stid != 0) "stid=${board.stid}" else "fid=${board.fid}"
            if (route == selected) return board
        }
        return null
    }

    private fun toggleSelectedSubscription(): Boolean {
        val board = selectedSubscription() ?: return false
        if (!mToolbarSubscription.isCurrent()) return true
        val change = mToolbarSubscription.begin(board)
        if (change != null) {
            SubscribeSubBoardTask().setSubscribed(
                board,
                change.isTargetChecked(),
                mToolbarSubscription.callbackFor(board, change),
            )
            activity?.invalidateOptionsMenu()
        }
        return true
    }

    override fun onResume() {
        super.onResume()
        resetFabScroll()
        val sessionChanged =
            mSubscriptionSession != null && !SubBoardSubscriptionOperations.isCurrent(mSubscriptionSession)
        val routeBefore = mRequestParam?.let(BoardSubTabs::routeKey)
        onSubscriptionsChanged(false)
        val routeAfter = mRequestParam?.let(BoardSubTabs::routeKey)
        if (sessionChanged && routeBefore == routeAfter) {
            mRequestParam?.let { param ->
                hasSyncedCurrentSourcePage1 = false
                wasPage1InFlight = false
                viewModel.switchBoard(param)
            }
        }
    }

    override fun onDestroy() {
        SubBoardSubscriptionOperations.unobserve(this)
        SubBoardOrderStore.getInstance().unobserve(this)
        super.onDestroy()
    }

    override fun onDetach() {
        SubBoardSubscriptionOperations.unobserve(this)
        SubBoardOrderStore.getInstance().unobserve(this)
        mSubscriptionSession = null
        super.onDetach()
    }

    fun startPostActivity() {
        val param = mRequestParam ?: return
        AppRouter
            .build(ARouterConstants.ACTIVITY_POST)
            .withInt(ParamKey.KEY_FID, param.fid)
            .withString(ParamKey.KEY_STID, if (param.stid != 0) param.stid.toString() else null)
            .withString(ParamKey.KEY_ACTION, "new")
            .navigation()
    }

    @Deprecated("Deprecated in Java")
    override fun onPrepareOptionsMenu(menu: Menu) {
        val param = mRequestParam
        val selected = selectedSubscription()
        val checked = if (selected == null) {
            param != null && ForumBoardViewModel.isBookmarkBoard(param.fid, param.stid)
        } else {
            mToolbarSubscription.checkedFor(selected)
        }
        val enabled = selected == null || !mToolbarSubscription.isPending(selected)

        val addBookmark = menu.findItem(R.id.menu_add_bookmark)
        val removeBookmark = menu.findItem(R.id.menu_remove_bookmark)
        addBookmark?.isEnabled = enabled
        removeBookmark?.isEnabled = enabled
        addBookmark?.setTitle(
            if (selected == null) R.string.menu_add_bookmark_board else R.string.sub_board_subscribe,
        )
        removeBookmark?.setTitle(
            if (selected == null) R.string.menu_remove_bookmark_board else R.string.sub_board_unsubscribe,
        )
        if (checked) {
            addBookmark?.isVisible = false
            removeBookmark?.isVisible = true
        } else {
            addBookmark?.isVisible = true
            removeBookmark?.isVisible = false
        }

        menu.findItem(R.id.menu_sub_board)?.setVisible(true)?.isEnabled = subBoardRows().isNotEmpty()

        if (param == null || (param.fid == 0 && param.stid == 0)) {
            addBookmark?.isVisible = false
            removeBookmark?.isVisible = false
        }

        menu.findItem(R.id.menu_board_head)?.isVisible = param?.boardHead != null

        @Suppress("DEPRECATION")
        super.onPrepareOptionsMenu(menu)
    }

    @Deprecated("Deprecated in Java")
    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        inflater.inflate(R.menu.topic_list_menu, menu)
        mOptionMenu = menu
        @Suppress("DEPRECATION")
        super.onCreateOptionsMenu(menu, inflater)
    }

    @Deprecated("Deprecated in Java")
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.menu_add_bookmark -> {
                if (toggleSelectedSubscription()) return true
                val param = mRequestParam ?: return true
                ForumBoardViewModel.addBookmarkBoard(
                    param.title.orEmpty(),
                    param.fid,
                    param.stid,
                    param.boardHead,
                )
                item.isVisible = false
                mOptionMenu?.findItem(R.id.menu_remove_bookmark)?.isVisible = true
                ToastUtils.showToast(R.string.toast_add_bookmark_board)
            }
            R.id.menu_remove_bookmark -> {
                if (toggleSelectedSubscription()) return true
                val param = mRequestParam ?: return true
                ForumBoardViewModel.removeBookmarkBoard(param.fid, param.stid)
                item.isVisible = false
                mOptionMenu?.findItem(R.id.menu_add_bookmark)?.isVisible = true
                ToastUtils.showToast(R.string.toast_remove_bookmark_board)
            }
            R.id.menu_sub_board -> showSubBoardList()
            R.id.menu_board_head -> {
                val param = mRequestParam ?: return true
                val tid = param.boardHead?.toIntOrNull()
                if (tid != null) {
                    ARouterUtils.build(ARouterConstants.ACTIVITY_TOPIC_CONTENT)
                        .withInt(ParamKey.KEY_TID, tid)
                        .withString(ParamKey.KEY_TITLE, "${param.title} - 版头")
                        .navigation(ContextUtils.getContext())
                }
            }
            else -> {
                @Suppress("DEPRECATION")
                return super.onOptionsItemSelected(item)
            }
        }
        return true
    }

    private fun subBoardRows(): List<SubBoard> =
        if (mBoardHomeParam != null) mBoardHomeSubs else mCurrentSubBoards

    private fun subBoardParentFid(): Int =
        mBoardHomeParam?.fid ?: (mRequestParam?.fid ?: 0)

    private fun showSubBoardList() {
        projectSubBoardConfirmation()
        val session = mSubscriptionSession ?: return
        val rows = subBoardRows()
        if (rows.isEmpty()) return
        val intent = Intent(context, LauncherSubActivity::class.java)
        intent.putExtra("fragment", BoardSubListFragment::class.java.name)
        intent.putExtra(ParamKey.KEY_TITLE, mBoardHomeParam?.title ?: mRequestParam?.title)
        intent.putExtra(ParamKey.KEY_FID, subBoardParentFid())
        intent.putExtra(ParamKey.KEY_STID, mBoardHomeParam?.stid ?: (mRequestParam?.stid ?: 0))
        intent.putExtra(BoardSubListFragment.EXTRA_SUBSCRIPTION_SESSION, session.resultToken())
        intent.putParcelableArrayListExtra(
            BoardSubListFragment.EXTRA_SUB_BOARDS,
            SubBoardSubscriptionOperations.snapshot(session, subBoardParentFid(), rows, true),
        )
        @Suppress("DEPRECATION")
        startActivityForResult(intent, ActivityUtils.REQUEST_CODE_SUB_BOARD)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == ActivityUtils.REQUEST_CODE_SUB_BOARD && resultCode == Activity.RESULT_OK) {
            mergeSavedSubBoards(data)
            projectSubBoardConfirmation()
            rebuildBoardTabs()
            if (data != null &&
                data.getBooleanExtra(BoardSubListFragment.EXTRA_ORDER_CHANGED, false) &&
                !data.getBooleanExtra(BoardSubListFragment.EXTRA_SUBSCRIPTION_CHANGED, false)
            ) {
                return
            }
            mRequestParam?.let { viewModel.loadPage(1, it) }
        }
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
    }

    private fun mergeSavedSubBoards(data: Intent?) {
        projectSubBoardConfirmation()
        val session = mSubscriptionSession ?: return
        if (data != null) {
            val dataSession = data.getStringExtra(BoardSubListFragment.EXTRA_SUBSCRIPTION_SESSION)
            if (dataSession != null && dataSession != session.resultToken()) return
        }
        if (data == null ||
            data.getIntExtra(ParamKey.KEY_FID, 0) != subBoardParentFid() ||
            subBoardRows().isEmpty()
        ) {
            return
        }
        @Suppress("DEPRECATION")
        val saved: List<SubBoard>? =
            data.getParcelableArrayListExtra<SubBoard>(BoardSubListFragment.EXTRA_SUB_BOARDS)
        val current = subBoardRows()
        if (saved == null) return
        // Keep current parent metadata/order and copy only confirmed state for the same board.
        // Immediate reentry must not depend on the authoritative read completing or succeeding.
        for (board in current) {
            for (completed in saved) {
                if (board.type == completed.type &&
                    board.fid == completed.fid &&
                    board.stid == completed.stid &&
                    board.tidStr == completed.tidStr &&
                    board.parentFidStr == completed.parentFidStr
                ) {
                    board.isChecked = completed.isChecked
                    break
                }
            }
        }
    }

    companion object {
        private const val STATE_HOME = "board_tabs_home"
        private const val STATE_SUBS = "board_tabs_subs"
        private const val STATE_SESSION = "board_tabs_session"
        private const val STATE_PROCESS = "board_tabs_process"
        private val PROCESS_TOKEN: String = UUID.randomUUID().toString()

        private fun sameTabs(a: List<BoardSubTabs.Tab>, b: List<BoardSubTabs.Tab>): Boolean {
            if (a.size != b.size) return false
            for (i in a.indices) {
                val ta = a[i]
                val tb = b[i]
                if (ta.key != tb.key ||
                    ta.title != tb.title ||
                    ta.fid != tb.fid ||
                    ta.stid != tb.stid ||
                    ta.boardHead != tb.boardHead
                ) {
                    return false
                }
            }
            return true
        }
    }
}
