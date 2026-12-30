package sp.phone.ui.fragment

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.TextUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.justwen.androidnga.base.router.AppRouter
import com.justwen.androidnga.ui.compose.miuix.MiuixFragment
import gov.anzong.androidnga.arouter.ARouterConstants
import gov.anzong.androidnga.base.util.ToastUtils
import gov.anzong.androidnga.ui.topic.TopicListChromeConfig
import gov.anzong.androidnga.ui.topic.TopicListEvent
import gov.anzong.androidnga.ui.topic.TopicListScreenCallbacks
import gov.anzong.androidnga.ui.topic.TopicListUiState
import gov.anzong.androidnga.ui.topic.TopicListViewModel
import gov.anzong.androidnga.ui.topic.topicListComposeView
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import sp.phone.common.ApiConstants
import sp.phone.common.PhoneConfiguration
import sp.phone.common.TopicHistoryManager
import sp.phone.common.UserManagerImpl
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.mvp.model.thread.ArticleNavigation
import sp.phone.param.ParamKey
import sp.phone.param.TopicListParam
import sp.phone.task.SubBoardSubscriptionOperations
import sp.phone.ui.scroll.FabScrollController
import sp.phone.ui.scroll.FabScrollPreferenceBinding
import sp.phone.util.ARouterUtils
import sp.phone.util.StringUtils

open class TopicSearchFragment : BaseFragment(), MiuixFragment {

    protected var mRequestParam: TopicListParam? = null

    protected lateinit var viewModel: TopicListViewModel

    protected val configFlow = MutableStateFlow(TopicListChromeConfig())

    protected val fabVisibleFlow = MutableStateFlow(true)

    protected open val isReplyList: Boolean
        get() = (mRequestParam?.searchPost ?: 0) > 0

    private var fabScrollController: FabScrollController? = null
    private var fabScrollPreferenceBinding: FabScrollPreferenceBinding? = null
    private var observedAccountSession: SubBoardSubscriptionOperations.Session? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        @Suppress("DEPRECATION")
        setHasOptionsMenu(true)
        @Suppress("DEPRECATION")
        mRequestParam = arguments?.getParcelable(ParamKey.KEY_PARAM)
        observedAccountSession = SubBoardSubscriptionOperations.session()
        super.onCreate(savedInstanceState)
        viewModel = ViewModelProvider(this)[TopicListViewModel::class.java]
        configFlow.update {
            it.copy(
                isReplyList = isReplyList,
                refreshEnabled = isRefreshEnabled(),
                showTopBar = shouldShowTopBar(),
                alwaysShowDivider = shouldAlwaysShowDivider(),
            )
        }
        setTitle()
    }

    protected open fun isRefreshEnabled(): Boolean = true

    protected open fun shouldShowTopBar(): Boolean = true

    protected open fun shouldAlwaysShowDivider(): Boolean =
        arguments?.getBoolean(ARG_ALWAYS_SHOW_DIVIDER, false) == true

    protected open fun initialLoadOnViewCreated(): Boolean = true

    protected open fun onCreateTitle(): String {
        val param = mRequestParam ?: return ""
        return when {
            !StringUtils.isEmpty(param.key) -> {
                if (param.content == 1) {
                    if (!StringUtils.isEmpty(param.fidGroup)) {
                        "搜索全站(包含正文):${param.key}"
                    } else {
                        "搜索(包含正文):${param.key}"
                    }
                } else {
                    if (!StringUtils.isEmpty(param.fidGroup)) {
                        "搜索全站:${param.key}"
                    } else {
                        "搜索:${param.key}"
                    }
                }
            }
            !StringUtils.isEmpty(param.author) -> {
                if (param.searchPost > 0) {
                    "搜索${param.author}的回复"
                } else {
                    "搜索${param.author}的主题"
                }
            }
            param.recommend == 1 -> "${param.title} - 精华区"
            param.twentyfour == 1 -> "${param.title} - 24小时热帖"
            !TextUtils.isEmpty(param.title) -> param.title.orEmpty()
            else -> ""
        }
    }

    protected open fun setTitle() {
        val title = onCreateTitle()
        if (title.isNotEmpty()) {
            updateChromeTitle(title)
        }
    }

    protected fun updateChromeTitle(title: String) {
        setTitle(title)
        mActivity?.setTitle(title)
        configFlow.update { it.copy(title = title) }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        configFlow.update {
            it.copy(
                isReplyList = isReplyList,
                refreshEnabled = isRefreshEnabled(),
                showTopBar = shouldShowTopBar(),
                alwaysShowDivider = shouldAlwaysShowDivider(),
            )
        }
        val fabAction = onFabClick()
        fabVisibleFlow.value = fabAction != null
        return topicListComposeView(
            activity = requireActivity(),
            lifecycleOwner = viewLifecycleOwner,
            uiStateFlow = viewModel.uiState,
            configFlow = configFlow,
            fabVisibleFlow = fabVisibleFlow,
            callbacks = TopicListScreenCallbacks(
                onRefresh = ::onRefreshRequested,
                onRetry = ::onRetryRequested,
                onLoadNextPage = ::onLoadNextPageRequested,
                onItemClick = ::onItemClick,
                deleteConfirmText = ::deleteConfirmText,
                onDelete = ::onDeleteTopic,
                onTitleClick = ::onTitleClick,
                onFabClick = fabAction,
                onScroll = ::onListScroll,
                onBoardTabSelected = ::onBoardTabSelected,
                bookmarkTarget = ::bookmarkTarget,
                onNavigateUp = onNavigateUp(),
            ),
        )
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        bindFabScroll()

        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.uiState.collect { state ->
                if (state.isRefreshing) {
                    resetFabScroll()
                }
                onUiStateUpdated(state)
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.events.collect { event ->
                onTopicEvent(event)
            }
        }

        val param = mRequestParam
        if (initialLoadOnViewCreated() &&
            param != null &&
            viewModel.requestParam == null &&
            viewModel.uiState.value.items.isEmpty() &&
            viewModel.uiState.value.failedPage == 0 &&
            !viewModel.uiState.value.isPageLoading
        ) {
            viewModel.loadPage(1, param)
        }
    }

    override fun onResume() {
        super.onResume()
        val param = mRequestParam
        if (!SubBoardSubscriptionOperations.isCurrent(observedAccountSession)) {
            observedAccountSession = SubBoardSubscriptionOperations.session()
            if (param != null && !param.loadCache && viewModel.requestParam != null) {
                reloadOnAccountSessionChanged(param)
            }
        }
    }

    protected open fun reloadOnAccountSessionChanged(param: TopicListParam) {
        viewModel.loadPage(1, param)
    }

    private fun bindFabScroll() {
        val hasFab = onFabClick() != null
        fabVisibleFlow.value = hasFab
        val controller = FabScrollController(hasFab) { visible ->
            fabVisibleFlow.value = visible
        }
        controller.setOwner(this)
        fabScrollController = controller
        fabScrollPreferenceBinding = FabScrollPreferenceBinding(controller)
    }

    override fun onDestroyView() {
        fabScrollPreferenceBinding?.close()
        fabScrollController?.close()
        fabScrollPreferenceBinding = null
        fabScrollController = null
        super.onDestroyView()
    }

    protected open fun onUiStateUpdated(state: TopicListUiState) = Unit

    protected open fun onTopicEvent(event: TopicListEvent) {
        when (event) {
            is TopicListEvent.Toast -> ToastUtils.info(event.message)
            is TopicListEvent.RemovalResult -> Unit
        }
    }

    protected open fun onTitleClick() {
        scrollToTopAndRefresh()
    }

    protected open fun scrollToTopAndRefresh() {
        resetFabScroll()
        viewModel.requestScrollToTop()
        if (isRefreshEnabled() && !viewModel.uiState.value.isPageLoading) {
            onRefreshRequested()
        }
    }

    protected open fun onRefreshRequested() {
        if (!isRefreshEnabled() || viewModel.uiState.value.isPageLoading) return
        mRequestParam?.let { viewModel.loadPage(1, it) }
    }

    protected open fun onRetryRequested() {
        viewModel.retryFailedPage()
    }

    protected open fun onLoadNextPageRequested() {
        viewModel.loadNextPage()
    }

    protected open fun onItemClick(info: ThreadPageInfo) {
        handleClickEvent(context, info, mRequestParam)
    }

    protected open fun deleteConfirmText(info: ThreadPageInfo): String? = null

    protected open fun onDeleteTopic(info: ThreadPageInfo) = Unit

    protected open fun onFabClick(): (() -> Unit)? = null

    protected open fun onNavigateUp(): (() -> Unit)? = {
        activity?.onBackPressedDispatcher?.onBackPressed()
    }

    protected open fun onListScroll(consumedY: Float, userInput: Boolean, atTop: Boolean) {
        if (isResumed) {
            fabScrollController?.onScroll(
                this,
                consumedY,
                userInput,
                atTop,
                viewModel.uiState.value.isRefreshing,
            )
        }
    }

    protected fun resetFabScroll() {
        fabScrollController?.reset()
    }

    protected open fun bookmarkTarget(): TopicListParam? = null

    protected open fun onBoardTabSelected(ownerToken: String, key: String) = Unit

    protected fun hasRemovalTarget(info: ThreadPageInfo?): Boolean =
        info != null && viewModel.uiState.value.items.any { it === info }

    companion object {
        const val REQUEST_IMPORT_CACHE = 0
        const val ARG_ALWAYS_SHOW_DIVIDER = "always_show_divider"

        fun handleClickEvent(context: Context?, info: ThreadPageInfo?, requestParam: TopicListParam?) {
            if (context == null || info == null) return
            if (info.isMirrorBoard) {
                ARouterUtils.build(ARouterConstants.ACTIVITY_TOPIC_LIST)
                    .withInt(ParamKey.KEY_FID, info.fid)
                    .withString(ParamKey.KEY_TITLE, info.subject)
                    .navigation(context)
            } else if ((info.type and ApiConstants.MASK_TYPE_ASSEMBLE) == ApiConstants.MASK_TYPE_ASSEMBLE) {
                val param = TopicListParam()
                param.title = info.subject
                param.stid = info.tid
                AppRouter.build(ARouterConstants.ACTIVITY_TOPIC_LIST)
                    .withParcelable(ParamKey.KEY_PARAM, param)
                    .navigation()
            } else {
                val param = ArticleNavigation.fromSearchResult(info, requestParam ?: TopicListParam())
                context.startActivity(Intent(context, PhoneConfiguration.getInstance().articleActivityClass).apply {
                    putExtra(ParamKey.KEY_PARAM, param)
                    if (param.pid > 0) putExtra("fromreplyactivity", 1)
                })
                TopicHistoryManager.getInstance().addTopicHistory(info)
            }
        }
    }
}
