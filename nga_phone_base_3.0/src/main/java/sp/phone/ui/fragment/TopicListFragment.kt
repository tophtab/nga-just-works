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

open class TopicListFragment :
    TopicSearchFragment(),
    SubBoardSubscriptionOperations.Observer,
    SubBoardOrderStore.Observer {

    private var subscriptionSession: SubBoardSubscriptionOperations.Session? = null
    private val toolbarSubscription = SubBoardSubscriptionState()
    private var boardTabsEnabled = false
    private var boardHomeParam: TopicListParam? = null
    private var boardHomeSubs = ArrayList<SubBoard>()
    private var currentSubBoards = ArrayList<SubBoard>()
    private var boardTabs: List<BoardSubTabs.Tab> = emptyList()
    private var optionMenu: Menu? = null

    private var lastSyncedPage1Version = 0L

    private fun aliveActivity(): Activity? =
        activity?.takeUnless { it.isFinishing || it.isDestroyed }

    override fun onCreate(savedInstanceState: Bundle?) {
        boardTabsEnabled = BoardSubTabs.isEnabled()
        if (savedInstanceState != null) {
            @Suppress("DEPRECATION")
            boardHomeParam = savedInstanceState.getParcelable(STATE_HOME)
            @Suppress("DEPRECATION")
            val saved: ArrayList<SubBoard>? = savedInstanceState.getParcelableArrayList(STATE_SUBS)
            val sameOwner = PROCESS_TOKEN == savedInstanceState.getString(STATE_PROCESS) &&
                SubBoardSubscriptionOperations.session().resultToken() == savedInstanceState.getString(STATE_SESSION)
            if (saved != null && sameOwner) {
                boardHomeSubs = saved
            } else if (boardHomeParam != null) {
                arguments?.putParcelable(ParamKey.KEY_PARAM, boardHomeParam!!.clone() as TopicListParam)
            }
        }
        super.onCreate(savedInstanceState)
        configFlow.value = configFlow.value.copy(collapsibleTopBar = true)
        if (boardHomeParam == null && mRequestParam != null) {
            boardHomeParam = mRequestParam!!.clone() as TopicListParam
        }
        (activity as? TopicListActivity)?.setBoardRequest(mRequestParam)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putParcelable(STATE_HOME, boardHomeParam)
        outState.putParcelableArrayList(STATE_SUBS, boardHomeSubs)
        outState.putString(STATE_SESSION, subscriptionSession?.resultToken().orEmpty())
        outState.putString(STATE_PROCESS, PROCESS_TOKEN)
    }

    override fun setTitle() {
        mRequestParam?.title?.let(::updateChromeTitle)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        projectSubBoardConfirmation()
        rebuildBoardTabs()
    }

    override fun onUiStateUpdated(state: TopicListUiState) {
        if (state.isInitialLoading || state.isRefreshing || state.failedPage != 0) return
        if (state.page1SyncVersion <= 0L || state.page1SyncVersion == lastSyncedPage1Version) return
        val param = mRequestParam ?: return
        val vmParam = viewModel.requestParam
        if (vmParam != null && BoardSubTabs.routeKey(vmParam) != BoardSubTabs.routeKey(param)) return

        lastSyncedPage1Version = state.page1SyncVersion

        currentSubBoards = ArrayList(state.subBoards)
        if (param.title == null && !state.boardName.isNullOrEmpty()) {
            param.title = state.boardName
            updateChromeTitle(state.boardName)
        }
        val homeParam = boardHomeParam
        if (homeParam != null && BoardSubTabs.routeKey(homeParam) == BoardSubTabs.routeKey(param)) {
            boardHomeParam = param.clone() as TopicListParam
            boardHomeSubs = ArrayList(state.subBoards)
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
        if (!SubBoardSubscriptionOperations.isCurrent(subscriptionSession)) {
            if (subscriptionSession != null) boardHomeSubs.clear()
            val session = SubBoardSubscriptionOperations.session()
            subscriptionSession = session
            SubBoardSubscriptionOperations.observe(session, subBoardParentFid(), this)
        }
        val session = subscriptionSession ?: return
        mRequestParam?.let { SubBoardSubscriptionOperations.projectConfirmed(session, it.fid, currentSubBoards) }
        boardHomeParam?.let { SubBoardSubscriptionOperations.projectConfirmed(session, it.fid, boardHomeSubs) }
        toolbarSubscription.attach(subBoardParentFid(), session, boardHomeSubs)
        if (boardTabsEnabled) {
            SubBoardOrderStore.getInstance().observe(orderScope(), session.resultToken(), this)
        }
    }

    override fun onSubscriptionsChanged(saved: Boolean) {
        val host = aliveActivity() ?: return
        projectSubBoardConfirmation()
        if (boardTabsEnabled) {
            rebuildBoardTabs()
            val homeParam = boardHomeParam
            val currentParam = mRequestParam
            if (homeParam != null && currentParam != null && boardTabs.none { it.key == BoardSubTabs.routeKey(currentParam) }) {
                selectBoardTab(BoardSubTabs.routeKey(homeParam))
            }
        }
        host.invalidateOptionsMenu()
    }

    private fun rebuildBoardTabs() {
        val homeParam = boardHomeParam
        if (homeParam == null || !boardTabsEnabled) {
            boardTabs = emptyList()
            publishBoardTabs(emptyList(), "", "")
            return
        }
        boardHomeSubs = ArrayList(SubBoardOrderStore.getInstance().project(orderScope(), boardHomeSubs))
        boardTabs = BoardSubTabs.build(homeParam, boardHomeSubs)
        if (boardTabs.size <= 1) {
            publishBoardTabs(emptyList(), "", "")
            return
        }
        publishBoardTabs(
            boardTabs,
            mRequestParam?.let(BoardSubTabs::routeKey).orEmpty(),
            subscriptionSession?.resultToken().orEmpty(),
        )
    }

    private fun publishBoardTabs(tabs: List<BoardSubTabs.Tab>, selectedKey: String, ownerToken: String) {
        val current = viewModel.uiState.value
        if (current.selectedTabKey == selectedKey && current.boardOwnerToken == ownerToken && sameTabs(current.subBoardTabs, tabs)) return
        viewModel.updateSubBoardTabs(tabs, selectedKey, ownerToken)
    }

    override fun onBoardTabSelected(ownerToken: String, key: String) {
        val session = subscriptionSession ?: return
        if (!boardTabsEnabled || !SubBoardSubscriptionOperations.isCurrent(session) || session.resultToken() != ownerToken || view == null) return
        selectBoardTab(key)
    }

    private fun selectBoardTab(key: String) {
        if (!boardTabsEnabled) return
        val host = aliveActivity() ?: return
        val homeParam = boardHomeParam ?: return
        val currentParam = mRequestParam ?: return
        if (view == null) return
        projectSubBoardConfirmation()
        val selected = BoardSubTabs.build(homeParam, boardHomeSubs).firstOrNull { it.key == key } ?: return
        if (key == BoardSubTabs.routeKey(currentParam)) return
        val nextParam = BoardSubTabs.request(homeParam, selected)
        mRequestParam = nextParam
        arguments?.putParcelable(ParamKey.KEY_PARAM, nextParam)
        (host as? TopicListActivity)?.setBoardRequest(nextParam)
        updateChromeTitle(nextParam.title.orEmpty())
        currentSubBoards = ArrayList()
        resetFabScroll()
        viewModel.requestScrollToTop()
        rebuildBoardTabs()
        host.invalidateOptionsMenu()
        viewModel.switchBoard(nextParam)
    }

    private fun orderScope() = SubBoardOrderStore.Scope(
        UserManagerImpl.getInstance().userId,
        subBoardParentFid(),
        boardHomeParam?.stid ?: (mRequestParam?.stid ?: 0),
    )

    override fun onOrderChanged() {
        if (!boardTabsEnabled || aliveActivity() == null || !SubBoardSubscriptionOperations.isCurrent(subscriptionSession)) return
        rebuildBoardTabs()
    }

    // A subscription action shares the star icon, but never changes local favorites.
    override fun bookmarkTarget(): TopicListParam? =
        mRequestParam?.takeIf { view != null && selectedSubscription() == null && (it.fid != 0 || it.stid != 0) }

    private fun selectedSubscription(): SubBoard? {
        val homeParam = boardHomeParam ?: return null
        val currentParam = mRequestParam ?: return null
        val selected = BoardSubTabs.routeKey(currentParam)
        if (BoardSubTabs.routeKey(homeParam) == selected) return null
        return boardHomeSubs.firstOrNull { (if (it.stid != 0) "stid=${it.stid}" else "fid=${it.fid}") == selected }
    }

    private fun toggleSelectedSubscription(): Boolean {
        val board = selectedSubscription() ?: return false
        if (!toolbarSubscription.isCurrent()) return true
        toolbarSubscription.begin(board)?.let { change ->
            SubscribeSubBoardTask().setSubscribed(board, change.isTargetChecked(), toolbarSubscription.callbackFor(board, change))
            activity?.invalidateOptionsMenu()
        }
        return true
    }

    override fun reloadOnAccountSessionChanged(param: TopicListParam) = Unit

    override fun onResume() {
        super.onResume()
        resetFabScroll()
        val sessionChanged = subscriptionSession != null && !SubBoardSubscriptionOperations.isCurrent(subscriptionSession)
        val routeBefore = mRequestParam?.let(BoardSubTabs::routeKey)
        onSubscriptionsChanged(false)
        val routeAfter = mRequestParam?.let(BoardSubTabs::routeKey)
        if (sessionChanged && routeBefore == routeAfter) {
            mRequestParam?.let { param ->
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
        subscriptionSession = null
        super.onDetach()
    }

    fun startPostActivity() {
        val param = mRequestParam ?: return
        AppRouter.build(ARouterConstants.ACTIVITY_POST)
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
            toolbarSubscription.checkedFor(selected)
        }
        val enabled = selected == null || !toolbarSubscription.isPending(selected)
        val hasBoardId = param != null && (param.fid != 0 || param.stid != 0)

        menu.findItem(R.id.menu_add_bookmark)?.apply {
            isEnabled = enabled
            setTitle(if (selected == null) R.string.menu_add_bookmark_board else R.string.sub_board_subscribe)
            isVisible = hasBoardId && !checked
        }
        menu.findItem(R.id.menu_remove_bookmark)?.apply {
            isEnabled = enabled
            setTitle(if (selected == null) R.string.menu_remove_bookmark_board else R.string.sub_board_unsubscribe)
            isVisible = hasBoardId && checked
        }
        menu.findItem(R.id.menu_sub_board)?.setVisible(true)?.isEnabled = subBoardRows().isNotEmpty()
        menu.findItem(R.id.menu_board_head)?.isVisible = param?.boardHead != null
        @Suppress("DEPRECATION")
        super.onPrepareOptionsMenu(menu)
    }

    @Deprecated("Deprecated in Java")
    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        inflater.inflate(R.menu.topic_list_menu, menu)
        optionMenu = menu
        @Suppress("DEPRECATION")
        super.onCreateOptionsMenu(menu, inflater)
    }

    @Deprecated("Deprecated in Java")
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.menu_add_bookmark -> {
                if (toggleSelectedSubscription()) return true
                val param = mRequestParam ?: return true
                ForumBoardViewModel.addBookmarkBoard(param.title.orEmpty(), param.fid, param.stid, param.boardHead)
                if (!ForumBoardViewModel.isBookmarkBoard(param.fid, param.stid)) {
                    ToastUtils.error(R.string.bookmark_group_save_failed)
                    return true
                }
                item.isVisible = false
                optionMenu?.findItem(R.id.menu_remove_bookmark)?.isVisible = true
                ToastUtils.showToast(R.string.toast_add_bookmark_board)
            }
            R.id.menu_remove_bookmark -> {
                if (toggleSelectedSubscription()) return true
                val param = mRequestParam ?: return true
                ForumBoardViewModel.removeBookmarkBoard(param.fid, param.stid)
                if (ForumBoardViewModel.isBookmarkBoard(param.fid, param.stid)) {
                    ToastUtils.error(R.string.bookmark_group_save_failed)
                    return true
                }
                item.isVisible = false
                optionMenu?.findItem(R.id.menu_add_bookmark)?.isVisible = true
                ToastUtils.showToast(R.string.toast_remove_bookmark_board)
            }
            R.id.menu_sub_board -> showSubBoardList()
            R.id.menu_board_head -> {
                val param = mRequestParam ?: return true
                param.boardHead?.toIntOrNull()?.let { tid ->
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

    private fun subBoardRows(): List<SubBoard> = if (boardHomeParam != null) boardHomeSubs else currentSubBoards
    private fun subBoardParentFid(): Int = boardHomeParam?.fid ?: (mRequestParam?.fid ?: 0)

    private fun showSubBoardList() {
        projectSubBoardConfirmation()
        val session = subscriptionSession ?: return
        val rows = subBoardRows().ifEmpty { return }
        val intent = Intent(context, LauncherSubActivity::class.java).apply {
            putExtra("fragment", BoardSubListFragment::class.java.name)
            putExtra(ParamKey.KEY_TITLE, boardHomeParam?.title ?: mRequestParam?.title)
            putExtra(ParamKey.KEY_FID, subBoardParentFid())
            putExtra(ParamKey.KEY_STID, boardHomeParam?.stid ?: (mRequestParam?.stid ?: 0))
            putExtra(BoardSubListFragment.EXTRA_SUBSCRIPTION_SESSION, session.resultToken())
            putParcelableArrayListExtra(
                BoardSubListFragment.EXTRA_SUB_BOARDS,
                SubBoardSubscriptionOperations.snapshot(session, subBoardParentFid(), rows, true),
            )
        }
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
            ) return
            mRequestParam?.let { viewModel.loadPage(1, it) }
        }
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
    }

    private fun mergeSavedSubBoards(data: Intent?) {
        projectSubBoardConfirmation()
        val session = subscriptionSession ?: return
        if (data == null) return
        val dataSession = data.getStringExtra(BoardSubListFragment.EXTRA_SUBSCRIPTION_SESSION)
        if (dataSession != null && dataSession != session.resultToken()) return
        if (data.getIntExtra(ParamKey.KEY_FID, 0) != subBoardParentFid() || subBoardRows().isEmpty()) return
        @Suppress("DEPRECATION")
        val saved: List<SubBoard> = data.getParcelableArrayListExtra(BoardSubListFragment.EXTRA_SUB_BOARDS) ?: return
        for (board in subBoardRows()) {
            saved.firstOrNull {
                board.type == it.type && board.fid == it.fid && board.stid == it.stid &&
                    board.tidStr == it.tidStr && board.parentFidStr == it.parentFidStr
            }?.let { board.isChecked = it.isChecked }
        }
    }

    companion object {
        private const val STATE_HOME = "board_tabs_home"
        private const val STATE_SUBS = "board_tabs_subs"
        private const val STATE_SESSION = "board_tabs_session"
        private const val STATE_PROCESS = "board_tabs_process"
        private val PROCESS_TOKEN: String = UUID.randomUUID().toString()

        private fun sameTabs(a: List<BoardSubTabs.Tab>, b: List<BoardSubTabs.Tab>): Boolean =
            a.size == b.size && a.indices.all { i ->
                val ta = a[i]; val tb = b[i]
                ta.key == tb.key && ta.title == tb.title && ta.fid == tb.fid && ta.stid == tb.stid && ta.boardHead == tb.boardHead
            }
    }
}
