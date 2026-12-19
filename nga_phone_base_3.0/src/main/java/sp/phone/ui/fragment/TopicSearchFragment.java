package sp.phone.ui.fragment;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.DividerItemDecoration;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.alibaba.android.arouter.launcher.ARouter;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeKt;
import com.justwen.androidnga.ui.compose.miuix.MiuixFragment;

import gov.anzong.androidnga.R;
import gov.anzong.androidnga.activity.BaseActivity;
import gov.anzong.androidnga.arouter.ARouterConstants;
import gov.anzong.androidnga.base.util.ContextUtils;
import gov.anzong.androidnga.base.widget.DividerItemDecorationEx;
import gov.anzong.androidnga.ui.miuix.MiuixTopicListBridge;
import gov.anzong.androidnga.ui.miuix.MiuixTopicListHost;
import gov.anzong.androidnga.ui.widget.ToolbarUtils;
import sp.phone.common.ApiConstants;
import sp.phone.common.PhoneConfiguration;
import sp.phone.common.TopicHistoryManager;
import sp.phone.mvp.model.entity.ThreadPageInfo;
import sp.phone.mvp.model.entity.TopicListInfo;
import sp.phone.mvp.model.thread.ArticleNavigation;
import sp.phone.mvp.presenter.TopicListPresenter;
import sp.phone.param.ArticleListParam;
import sp.phone.param.ParamKey;
import sp.phone.param.TopicListParam;
import sp.phone.ui.adapter.BaseAppendableAdapter;
import sp.phone.ui.adapter.ReplyListAdapter;
import sp.phone.ui.adapter.TopicListAdapter;
import sp.phone.ui.scroll.FabScrollController;
import sp.phone.ui.scroll.FabScrollPreferenceBinding;
import sp.phone.util.ARouterUtils;
import sp.phone.util.StringUtils;
import sp.phone.view.LoadingLayout;
import sp.phone.view.RecyclerViewEx;
import sp.phone.view.behavior.ScrollAwareFabBehavior;

public class TopicSearchFragment extends BaseFragment implements View.OnClickListener, MiuixFragment,
        MiuixTopicListHost {

    private static final String TAG = TopicSearchFragment.class.getSimpleName();

    public static final int REQUEST_IMPORT_CACHE = 0;

    protected TopicListParam mRequestParam;

    protected BaseAppendableAdapter mAdapter;

    protected TopicListInfo mTopicListInfo;

    public SwipeRefreshLayout mSwipeRefreshLayout;

    public RecyclerViewEx mListView;

    public LoadingLayout mLoadingView;

    protected TopicListPresenter mPresenter;
    private TopicListLoadUi mClassicStatus;

    /** Non null while the Miuix appearance renders this list; mirrors {@link #mAdapter}. */
    protected MiuixTopicListBridge mMiuix;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        setHasOptionsMenu(true);
        mRequestParam = getArguments().getParcelable(ParamKey.KEY_PARAM);
        super.onCreate(savedInstanceState);
        setTitle();
        mPresenter = onCreatePresenter();
        getLifecycle().addObserver(mPresenter);
    }

    protected TopicListPresenter onCreatePresenter() {
        ViewModelProvider viewModelProvider = new ViewModelProvider(this);
        TopicListPresenter topicListPresenter = viewModelProvider.get(TopicListPresenter.class);
        topicListPresenter.setRequestParam(mRequestParam);
        return topicListPresenter;
    }

    protected void setTitle() {
        if (!StringUtils.isEmpty(mRequestParam.key)) {
            if (mRequestParam.content == 1) {
                if (!StringUtils.isEmpty(mRequestParam.fidGroup)) {
                    setTitle("搜索全站(包含正文):" + mRequestParam.key);
                } else {
                    setTitle("搜索(包含正文):" + mRequestParam.key);
                }
            } else {
                if (!StringUtils.isEmpty(mRequestParam.fidGroup)) {
                    setTitle("搜索全站:" + mRequestParam.key);
                } else {
                    setTitle("搜索:" + mRequestParam.key);
                }
            }
        } else if (!StringUtils.isEmpty(mRequestParam.author)) {
            if (mRequestParam.searchPost > 0) {
                final String title = "搜索" + mRequestParam.author + "的回复";
                setTitle(title);
            } else {
                final String title = "搜索" + mRequestParam.author + "的主题";
                setTitle(title);
            }
        } else if (mRequestParam.recommend == 1) {
            setTitle(mRequestParam.title + " - 精华区");
        } else if (mRequestParam.twentyfour == 1) {
            setTitle(mRequestParam.title + " - 24小时热帖");
        } else if (!TextUtils.isEmpty(mRequestParam.title)) {
            setTitle(mRequestParam.title);
        }
    }


    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        int layoutId = R.layout.fragment_topic_list;
        return wrapMiuix(inflater.inflate(layoutId, container, false));
    }

    /**
     * Wraps the classic view in a Miuix page when the Miuix appearance is active. The classic
     * views stay (hidden) so view bindings, the adapter and every observer keep working;
     * the Miuix page renders what the adapter holds.
     */
    protected View wrapMiuix(View classicView) {
        if (!MiuixChromeKt.isMiuixHost(getActivity())) {
            return classicView;
        }
        mMiuix = new MiuixTopicListBridge(this, this, mRequestParam.searchPost > 0);
        return mMiuix.wrap(classicView);
    }

    protected void bindViews(View view) {
        mSwipeRefreshLayout = view.findViewById(R.id.swipe_refresh);
        mListView = view.findViewById(R.id.list);
        mLoadingView = view.findViewById(R.id.loading_view);
    }

    @Override
    public void onViewCreated(View view, Bundle savedInstanceState) {
        bindViews(view);
        mLoadingView.bindToLifecycle(getViewLifecycleOwner());
        ((BaseActivity) getActivity()).setupToolbar();

        if (mRequestParam.searchPost > 0) {
            mAdapter = new ReplyListAdapter(getContext());
            mListView.addItemDecoration(new DividerItemDecoration(getContext(), DividerItemDecoration.VERTICAL));

        } else {

            mAdapter = new TopicListAdapter(getContext());
        }

        mAdapter.setOnClickListener(this);

        mListView.setLayoutManager(new LinearLayoutManager(getContext()));
        mListView.setOnNextPageLoadListener(this::onMiuixLoadNextPage);
        mListView.setAdapter(mAdapter);
        boolean local = mRequestParam.loadCache;
        if (local) mSwipeRefreshLayout.setEnabled(false);
        if (mMiuix != null) {
            if (local) mMiuix.setLocalEmptyText(getString(R.string.topic_cache_empty));
            mMiuix.attach(mAdapter);
        } else {
            mClassicStatus = new TopicListLoadUi(view, local, this::onMiuixRetry);
        }
        bindFabScroll(view);
        if (PhoneConfiguration.getInstance().useSolidColorBackground()) {
            int padding = PhoneConfiguration.getInstance().useSolidColorBackground() ? ContextUtils.getDimension(R.dimen.topic_list_item_padding) : 0;
            mListView.addItemDecoration(new DividerItemDecorationEx(view.getContext(), padding, DividerItemDecoration.VERTICAL));
        }

        mSwipeRefreshLayout.setOnRefreshListener(this::onMiuixRefresh);
        super.onViewCreated(view, savedInstanceState);

        mPresenter.getFirstTopicList().observe(getViewLifecycleOwner(), topicListInfo -> {
            if (topicListInfo == null) {
                mTopicListInfo = null;
                clearData();
                return;
            }
            if (mAdapter.getItemCount() > 0) scrollTo(0);
            clearData();
            setData(topicListInfo);
            if (mMiuix != null) mMiuix.markLoaded();
            renderLoadingState();
        });
        mPresenter.getNextTopicList().observe(getViewLifecycleOwner(), data -> {
            if (data == null) return;
            mPresenter.replayFrom(mAdapter.getNextPage(), this::setData);
            renderLoadingState();
        });
        mPresenter.getErrorMsg().observe(getViewLifecycleOwner(), error -> {
            if (error != null && mPresenter.getFailedPage() > 0) renderLoadingState();
        });
        mPresenter.isRefreshing().observe(getViewLifecycleOwner(), ignored -> renderLoadingState());

        ToolbarUtils.setOnTitleClickListener(view.findViewById(R.id.toolbar), v -> onTitleClick());
    }

    /**
     * 点标题回到顶部并刷新。
     */
    protected void onTitleClick() {
        scrollToTopAndRefresh();
    }

    /**
     * 回到顶部并重新加载第一页。缓存列表加载完会关掉下拉刷新，这里跟着一起停，只回顶部。
     */
    protected void scrollToTopAndRefresh() {
        scrollTo(0);
        if (mSwipeRefreshLayout.isEnabled() && !isRefreshing()) {
            mPresenter.loadPage(1, mRequestParam);
        }
    }

    /** Pull-to-refresh of the Miuix page; mirrors the classic SwipeRefreshLayout listener. */
    @Override
    public void onMiuixRefresh() {
        if (mSwipeRefreshLayout.isEnabled() && !isRefreshing()) {
            mPresenter.loadPage(1, mRequestParam);
        } else {
            renderLoadingState();
        }
    }

    @Override
    public void onMiuixLoadNextPage() {
        if (!isRefreshing() && !mRequestParam.loadCache
                && TopicListLoadUi.canAppend(mAdapter, mPresenter.getFailedPage())) {
            mPresenter.loadNextPage(mAdapter.getNextPage(), mRequestParam);
        }
    }

    @Override
    public void onMiuixRetry() {
        if (!isMiuixRefreshEnabled() || isRefreshing()) return;
        mPresenter.retryFailedPage();
        renderLoadingState();
    }

    private void renderLoadingState() {
        boolean loading = mPresenter.isPageLoading();
        boolean appending = mPresenter.isAppending();
        int failedPage = mPresenter.getFailedPage();
        boolean initial = loading && mAdapter.getItemCount() == 0;
        boolean refreshing = loading && !appending && !initial && !mRequestParam.loadCache;
        if (mClassicStatus != null) {
            if (!initial && mLoadingView.getVisibility() == View.VISIBLE) hideLoadingView();
            setRefreshing(refreshing);
            mClassicStatus.render(loading, appending, failedPage);
        }
        if (mMiuix != null) {
            if (initial) mMiuix.beginBoardSwitch();
            mMiuix.setRefreshing(refreshing);
            mMiuix.setAppending(appending);
            mMiuix.setLoadError(failedPage);
            if (mRequestParam.loadCache) mMiuix.setLocalEmptyText(getString(
                    failedPage > 0 ? R.string.topic_cache_failed : R.string.topic_cache_empty));
        }
    }

    /** Whether pull-to-refresh applies; caches disable it after loading. */
    @Override
    public boolean isMiuixRefreshEnabled() {
        return mSwipeRefreshLayout == null || mSwipeRefreshLayout.isEnabled();
    }

    /** Title tap on the Miuix top app bar; same action as the classic toolbar title. */
    @Override
    public void onMiuixTitleClick() {
        onTitleClick();
    }

    private FabScrollController mFabScroll;
    private ScrollAwareFabBehavior mFabBehavior;
    private FabScrollPreferenceBinding mFabScrollPreference;

    private void bindFabScroll(View view) {
        if (mMiuix == null) {
            // The XML-declared behavior owns the classic FAB; it receives nested pre-scroll directly.
            // Only the board list layout mounts that FAB: favorites, cache and search pages share
            // fragment_topic_list, which has no fab_post and therefore no behavior to bind.
            FloatingActionButton fab = view.findViewById(R.id.fab_post);
            if (fab == null) return;
            mFabBehavior = (ScrollAwareFabBehavior)
                    ((CoordinatorLayout.LayoutParams) fab.getLayoutParams()).getBehavior();
            mFabScrollPreference = new FabScrollPreferenceBinding(mFabBehavior);
            return;
        }
        // Search/cache/local-list pages without an action must remain actionless.
        mFabScroll = new FabScrollController(miuixFabAction() != null,
                visible -> mMiuix.setFabVisible(visible));
        mFabScroll.setOwner(this);
        mFabScrollPreference = new FabScrollPreferenceBinding(mFabScroll);
    }

    @Override
    public void onMiuixFabScroll(float consumedY, boolean userInput, boolean atTop) {
        if (mFabScroll != null && isResumed()) {
            boolean refreshing = mMiuix != null ? mMiuix.isRefreshing() : isRefreshing();
            mFabScroll.onScroll(this, consumedY, userInput, atTop, refreshing);
        }
    }

    protected void resetFabScroll() {
        if (mFabScroll != null) mFabScroll.reset();
        if (mFabBehavior != null) mFabBehavior.reset();
    }

    @Override
    public void onDestroyView() {
        if (mFabScrollPreference != null) mFabScrollPreference.close();
        if (mFabScroll != null) mFabScroll.close();
        mFabScrollPreference = null;
        mFabScroll = null;
        mFabBehavior = null;
        if (mMiuix != null) mMiuix.detach();
        mMiuix = null;
        mClassicStatus = null;
        super.onDestroyView();
    }

    /** Row tap on the Miuix page; the classic adapter passes the item through the view tag. */
    @Override
    public void onMiuixItemClick(ThreadPageInfo info) {
        View tagged = new View(requireContext());
        tagged.setTag(info);
        onClick(tagged);
    }

    /**
     * Long-press delete confirmation for the Miuix page, or null when rows cannot be deleted.
     * Subclasses that delete on long press return their confirmation text.
     */
    @Override
    public String miuixDeleteConfirmText(ThreadPageInfo info) {
        return null;
    }

    /** A confirmation may outlive a rebind or replacement; only the original row may act. */
    protected boolean hasRemovalTarget(ThreadPageInfo info) {
        if (info == null || mAdapter == null) return false;
        for (int i = 0; i < mAdapter.getItemCount(); i++) {
            if (mAdapter.getItem(i) == info) return true;
        }
        return false;
    }

    /** Confirmed long-press delete on the Miuix page. */
    @Override
    public void onMiuixDelete(ThreadPageInfo info) {
    }

    /** Primary action of the Miuix page (the board list's post button), or null. */
    @Override
    public Runnable miuixFabAction() {
        return null;
    }



    public void scrollTo(int position) {
        resetFabScroll();
        mListView.scrollToPosition(position);
        if (position == 0 && mMiuix != null) {
            mMiuix.scrollToTop();
        }
    }

    public void setNextPageEnabled(boolean enabled) {
        mAdapter.setNextPageEnabled(enabled);
    }

    public void removeTopic(int position) {

    }

    public void removeTopic(ThreadPageInfo pageInfo) {

    }

    public void hideLoadingView() {
        if (mLoadingView.getVisibility() == View.VISIBLE) {
            mLoadingView.setVisibility(View.GONE);
            mSwipeRefreshLayout.setVisibility(View.VISIBLE);
        }
    }

    public void setRefreshing(boolean refreshing) {
        if (refreshing) resetFabScroll();
        if (mSwipeRefreshLayout.getVisibility() == View.VISIBLE) {
            mSwipeRefreshLayout.setRefreshing(refreshing);
        }
    }

    public boolean isRefreshing() {
        return mPresenter != null && mPresenter.isPageLoading();
    }

    public void setData(TopicListInfo result) {
        mTopicListInfo = result;
        mAdapter.setData(result.getThreadPageList());
        mAdapter.setNextPageEnabled(!mRequestParam.loadCache && !result.getThreadPageList().isEmpty()
                && result.hasMoreHotTopics());
    }

    public void clearData() {
        mAdapter.setData(null);
    }

    @Override
    public void onClick(View view) {
        ThreadPageInfo info = (ThreadPageInfo) view.getTag();
        handleClickEvent(view.getContext(), info, mRequestParam);
    }

    public static void handleClickEvent(Context context, ThreadPageInfo info, TopicListParam requestParam) {

        if (info.isMirrorBoard()) {
            ARouterUtils.build(ARouterConstants.ACTIVITY_TOPIC_LIST)
                    .withInt(ParamKey.KEY_FID, info.getFid())
                    .withString(ParamKey.KEY_TITLE, info.getSubject())
                    .navigation(context);
        } else if ((info.getType() & ApiConstants.MASK_TYPE_ASSEMBLE) == ApiConstants.MASK_TYPE_ASSEMBLE) {
            TopicListParam param = new TopicListParam();
            param.title = info.getSubject();
            param.stid = info.getTid();
            ARouter.getInstance().build(ARouterConstants.ACTIVITY_TOPIC_LIST)
                    .withParcelable(ParamKey.KEY_PARAM, param)
                    .navigation();

        } else {

            ArticleListParam param = ArticleNavigation.fromSearchResult(info, requestParam);

            Intent intent = new Intent();
            Bundle bundle = new Bundle();
            bundle.putParcelable(ParamKey.KEY_PARAM, param);
            intent.putExtras(bundle);
            intent.setClass(context, PhoneConfiguration.getInstance().articleActivityClass);
            context. startActivity(intent);
            TopicHistoryManager.getInstance().addTopicHistory(info);
        }
    }


}
