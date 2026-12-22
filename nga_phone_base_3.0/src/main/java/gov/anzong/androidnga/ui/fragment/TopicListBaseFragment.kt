package gov.anzong.androidnga.ui.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.lifecycle.ViewModelProvider
import com.justwen.androidnga.ui.compose.miuix.MiuixFragment
import gov.anzong.androidnga.ui.topic.TopicListChromeConfig
import gov.anzong.androidnga.ui.topic.TopicListScreenCallbacks
import gov.anzong.androidnga.ui.topic.TopicListViewModel
import gov.anzong.androidnga.ui.topic.topicListComposeView
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import sp.phone.common.UserManagerImpl
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.param.ParamKey
import sp.phone.param.TopicListParam
import sp.phone.task.SubBoardSubscriptionOperations
import sp.phone.ui.fragment.TopicSearchFragment

/**
 * 主题列表Base实现类，提供了列表解析、下拉刷新、上拉加载更多功能
 */
open class TopicListBaseFragment : BaseFragment(), MiuixFragment {

    protected var mRequestParam: TopicListParam? = null

    protected lateinit var viewModel: TopicListViewModel

    protected val configFlow = MutableStateFlow(TopicListChromeConfig())

    protected val fabVisibleFlow = MutableStateFlow(true)

    private var observedAccountSession: SubBoardSubscriptionOperations.Session? = null

    /** Whether rows are reply search results (shown with the reply text). */
    protected open val isReplyList: Boolean
        get() = (mRequestParam?.searchPost ?: 0) > 0

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mRequestParam = arguments?.getParcelable(ParamKey.KEY_PARAM)
        observedAccountSession = SubBoardSubscriptionOperations.session()
        viewModel = ViewModelProvider(this)[TopicListViewModel::class.java]
        configFlow.update { it.copy(isReplyList = isReplyList, alwaysShowDivider = true) }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = topicListComposeView(
        activity = requireActivity(),
        lifecycleOwner = viewLifecycleOwner,
        uiStateFlow = viewModel.uiState,
        configFlow = configFlow,
        fabVisibleFlow = fabVisibleFlow,
        callbacks = createCallbacks(),
    )

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val param = mRequestParam
        val state = viewModel.uiState.value
        if (param != null &&
            viewModel.requestParam == null &&
            state.items.isEmpty() &&
            state.failedPage == 0 &&
            !state.isPageLoading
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
                viewModel.loadPage(1, param)
            }
        }
    }

    protected open fun createCallbacks(): TopicListScreenCallbacks = TopicListScreenCallbacks(
        onRefresh = {
            val param = mRequestParam
            if (configFlow.value.refreshEnabled && param != null && !viewModel.uiState.value.isPageLoading) {
                viewModel.loadPage(1, param)
            }
        },
        onRetry = { viewModel.retryFailedPage() },
        onLoadNextPage = { viewModel.loadNextPage() },
        onItemClick = { info -> onItemClick(info) },
        deleteConfirmText = { info -> deleteConfirmText(info) },
        onDelete = { info -> onDelete(info) },
        onTitleClick = { onTitleClick() },
    )

    /**
     * 点标题回到顶部并刷新。
     */
    protected open fun onTitleClick() {
        viewModel.requestScrollToTop()
        val param = mRequestParam
        if (configFlow.value.refreshEnabled && param != null && !viewModel.uiState.value.isPageLoading) {
            viewModel.loadPage(1, param)
        }
    }

    protected open fun onItemClick(info: ThreadPageInfo) {
        TopicSearchFragment.handleClickEvent(context, info, mRequestParam)
    }

    protected open fun deleteConfirmText(info: ThreadPageInfo): String? = null

    protected open fun onDelete(info: ThreadPageInfo) = Unit
}
