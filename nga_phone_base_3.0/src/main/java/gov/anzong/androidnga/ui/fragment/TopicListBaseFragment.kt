package gov.anzong.androidnga.ui.fragment

import android.os.Bundle
import android.view.View
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import gov.anzong.androidnga.R
import com.justwen.androidnga.ui.compose.miuix.MiuixFragment
import com.justwen.androidnga.ui.compose.miuix.isMiuixHost
import gov.anzong.androidnga.base.widget.DividerItemDecorationEx
import gov.anzong.androidnga.ui.miuix.MiuixTopicListBridge
import gov.anzong.androidnga.ui.miuix.MiuixTopicListHost
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.mvp.model.entity.TopicListInfo
import sp.phone.view.LoadingLayout
import sp.phone.mvp.presenter.TopicListPresenter
import sp.phone.param.ParamKey
import sp.phone.param.TopicListParam
import sp.phone.ui.adapter.BaseAppendableAdapter
import sp.phone.ui.adapter.TopicListAdapter
import sp.phone.ui.fragment.TopicListFragment
import sp.phone.ui.fragment.TopicListLoadUi
import sp.phone.view.RecyclerViewEx

/**
 * 主题列表Base实现类，提供了列表解析、下拉刷新、上拉加载更多功能
 */
open class TopicListBaseFragment : BaseFragment(R.layout.fragment_topic_list_base), View.OnClickListener,
    MiuixFragment, MiuixTopicListHost {

    protected lateinit var mRefreshLayout: SwipeRefreshLayout;

    protected lateinit var mListView: RecyclerViewEx;

    protected var mRequestParam: TopicListParam? = null

    protected lateinit var mPresenter: TopicListPresenter

    protected lateinit var mAdapter: BaseAppendableAdapter<ThreadPageInfo, *>

    /** Non null while the Miuix appearance renders this list; mirrors [mAdapter]. */
    protected var mMiuix: MiuixTopicListBridge? = null

    /** Whether rows are reply search results (shown with the reply text). */
    protected open val isReplyList: Boolean
        get() = (mRequestParam?.searchPost ?: 0) > 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mRequestParam = requireArguments().getParcelable(ParamKey.KEY_PARAM)
        mPresenter = onCreatePresenter()
        lifecycle.addObserver(mPresenter)
    }

    private var mClassicStatus: TopicListLoadUi? = null

    private fun initState() {
        mPresenter.firstTopicList.observe(viewLifecycleOwner) { page ->
            if (page == null) {
                mAdapter.clear()
            } else {
                if (mAdapter.itemCount > 0) {
                    mListView.scrollToPosition(0)
                    mMiuix?.scrollToTop()
                }
                mAdapter.clear()
                publishPage(page)
                mMiuix?.markLoaded()
                renderLoadingState()
            }
        }
        mPresenter.nextTopicList.observe(viewLifecycleOwner) { page ->
            if (page != null) {
                mPresenter.replayFrom(mAdapter.nextPage, ::publishPage)
                renderLoadingState()
            }
        }
        mPresenter.errorMsg.observe(viewLifecycleOwner) { error ->
            if (error != null && mPresenter.failedPage > 0) renderLoadingState()
        }
        mPresenter.isRefreshing.observe(viewLifecycleOwner) { renderLoadingState() }
    }

    private fun publishPage(page: TopicListInfo) {
        mAdapter.setData(page.threadPageList)
        mAdapter.setNextPageEnabled(page.threadPageList.isNotEmpty() && page.hasMoreHotTopics())
    }

    private fun renderLoadingState() {
        val loading = mPresenter.isPageLoading
        val appending = mPresenter.isAppending
        val initial = loading && mAdapter.itemCount == 0
        val refreshing = loading && !appending && !initial
        mClassicStatus?.let {
            mRefreshLayout.isRefreshing = refreshing
            it.render(loading, appending, mPresenter.failedPage)
        }
        mMiuix?.let {
            if (initial) it.beginBoardSwitch()
            it.setRefreshing(refreshing)
            it.setAppending(appending)
            it.setLoadError(mPresenter.failedPage)
        }
    }

    /**
     * Wraps the classic view in the Miuix topic list in the Miuix appearance. The classic views
     * stay (hidden) and keep the adapter, paging and observers.
     */
    protected fun wrapMiuix(classicView: View): View {
        if (!isMiuixHost(activity)) {
            return classicView
        }
        return MiuixTopicListBridge(this, this, isReplyList).also { mMiuix = it }.wrap(classicView)
    }

    protected open fun onCreatePresenter(): TopicListPresenter {
        val viewModelProvider = ViewModelProvider(this)
        val topicListPresenter = viewModelProvider[TopicListPresenter::class.java]
        topicListPresenter.setRequestParam(mRequestParam)
        return topicListPresenter
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        mRefreshLayout = view.findViewById(R.id.swipe_refresh)
        mRefreshLayout.setOnRefreshListener { onMiuixRefresh() }

        mAdapter = createAdapter()
        mAdapter.setOnClickListener(this)
        mListView = view.findViewById(R.id.list)
        mListView.layoutManager = LinearLayoutManager(context)
        mListView.adapter = mAdapter
        mMiuix?.attach(mAdapter)
        val padding = resources.getDimension(R.dimen.topic_list_item_padding)
        mListView.addItemDecoration(DividerItemDecorationEx(view.context, padding.toInt(), DividerItemDecoration.VERTICAL))
        mListView.setOnNextPageLoadListener { onMiuixLoadNextPage() }
        if (mMiuix == null) {
            view.findViewById<LoadingLayout>(R.id.loading_view).bindToLifecycle(viewLifecycleOwner)
            mClassicStatus = TopicListLoadUi(view, false, ::onMiuixRetry)
        }
        initState()
    }

    override fun onDestroyView() {
        mMiuix?.detach()
        mMiuix = null
        mClassicStatus = null
        super.onDestroyView()
    }

    open fun createAdapter(): BaseAppendableAdapter<ThreadPageInfo, *> {
        return TopicListAdapter(context)
    }

    /**
     * 点标题回到顶部并刷新。
     */
    protected open fun onTitleClick() {
        mListView.scrollToPosition(0)
        mMiuix?.scrollToTop()
        if (mRefreshLayout.isEnabled && !mPresenter.isPageLoading) {
            mPresenter.loadPage(1, mRequestParam)
        }
    }

    override fun onClick(v: View?) {
        TopicListFragment.handleClickEvent(context, v?.tag as ThreadPageInfo?, mRequestParam)
    }

    // ---- Miuix page: the same actions the classic views trigger ----

    override fun isMiuixRefreshEnabled(): Boolean = mRefreshLayout.isEnabled

    override fun onMiuixRefresh() {
        if (!mPresenter.isPageLoading) mPresenter.loadPage(1, mRequestParam)
        renderLoadingState()
    }

    override fun onMiuixRetry() {
        if (mPresenter.isPageLoading) return
        mPresenter.retryFailedPage()
        renderLoadingState()
    }

    override fun onMiuixLoadNextPage() {
        if (!mPresenter.isPageLoading && TopicListLoadUi.canAppend(mAdapter, mPresenter.failedPage)) {
            mPresenter.loadNextPage(mAdapter.nextPage, mRequestParam)
        }
    }

    override fun onMiuixItemClick(info: ThreadPageInfo) {
        TopicListFragment.handleClickEvent(context, info, mRequestParam)
    }

    override fun miuixDeleteConfirmText(info: ThreadPageInfo): String? = null

    override fun onMiuixDelete(info: ThreadPageInfo) = Unit

    override fun onMiuixTitleClick() = onTitleClick()

    override fun miuixFabAction(): Runnable? = null


}
