package sp.phone.ui.fragment

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import androidx.core.view.MenuProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import com.alibaba.fastjson2.JSON
import com.justwen.androidnga.ui.compose.miuix.MiuixFragment
import gov.anzong.androidnga.R
import gov.anzong.androidnga.common.ui.dialog.ConfirmDialog
import gov.anzong.androidnga.ui.topic.TopicListChromeConfig
import gov.anzong.androidnga.ui.topic.TopicListScreenCallbacks
import gov.anzong.androidnga.ui.topic.TopicListViewModel
import gov.anzong.androidnga.ui.topic.topicListComposeView
import gov.anzong.androidnga.ui.widget.ToolbarUtils
import kotlinx.coroutines.flow.MutableStateFlow
import sp.phone.common.PhoneConfiguration
import sp.phone.common.TopicHistoryManager
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.param.ArticleListParam
import sp.phone.param.ParamKey

/**
 * Created by Justwen on 2018/1/17.
 */
class TopicHistoryFragment : BaseFragment(), MiuixFragment {

    private lateinit var viewModel: TopicListViewModel

    private lateinit var topicHistoryManager: TopicHistoryManager

    private val configFlow = MutableStateFlow(
        TopicListChromeConfig(
            refreshEnabled = false,
            showTopBar = false,
        ),
    )

    private val fabVisibleFlow = MutableStateFlow(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        topicHistoryManager = TopicHistoryManager.getInstance()
        viewModel = ViewModelProvider(this)[TopicListViewModel::class.java]
        val pageTitle = getString(R.string.label_activity_topic_history)
        setTitle(pageTitle)
        configFlow.value = TopicListChromeConfig(
            refreshEnabled = false,
            // Classic mode is hosted inside LauncherSubActivity's programmatic toolbar template
            // (which already provides R.id.toolbar + options menu); Miuix mode draws its own bar.
            showTopBar = false,
            title = pageTitle,
            removalTitle = getString(R.string.delete_history_title),
            removalActionText = getString(R.string.delete_history_action),
            emptyText = getString(R.string.topic_history_empty),
            swipeToDelete = true,
            alwaysShowDivider = true,
        )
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
        callbacks = TopicListScreenCallbacks(
            onItemClick = ::openTopic,
            deleteConfirmText = { getString(R.string.delete_history_confirm_text) },
            onDelete = { info ->
                topicHistoryManager.removeTopicHistory(info)
                refreshHistory()
            },
            onTitleClick = { viewModel.requestScrollToTop() },
        ),
    )

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        requireActivity().addMenuProvider(
            object : MenuProvider {
                override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
                    menuInflater.inflate(R.menu.settings_black_list_option_menu, menu)
                }

                override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
                    if (menuItem.itemId == R.id.menu_delete_all) {
                        activity?.let { act ->
                            ConfirmDialog.showConfirmDialog(act, "确认删除所有浏览历史吗") {
                                topicHistoryManager.removeAllTopicHistory()
                                refreshHistory()
                            }
                        }
                        return true
                    }
                    return false
                }
            },
            viewLifecycleOwner,
            Lifecycle.State.RESUMED,
        )
        refreshHistory()
        // 浏览历史是本地列表，没有东西可刷新，点标题只回顶部。工具栏属于宿主 Activity，
        // 这个 Fragment 的布局里没有。
        ToolbarUtils.setOnTitleClickListener(requireActivity().findViewById(R.id.toolbar)) {
            viewModel.requestScrollToTop()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshHistory()
    }

    private fun refreshHistory() {
        viewModel.setLocalItems(
            items = topicHistoryManager.topicHistoryList.toList(),
            localEmptyText = getString(R.string.topic_history_empty),
        )
    }

    private fun openTopic(info: ThreadPageInfo) {
        val param = ArticleListParam().apply {
            tid = info.tid
            page = info.page
            title = info.subject
            topicInfo = JSON.toJSONString(info)
        }
        val intent = Intent().apply {
            putExtras(Bundle().apply { putParcelable(ParamKey.KEY_PARAM, param) })
            setClass(requireContext(), PhoneConfiguration.getInstance().articleActivityClass)
        }
        startActivity(intent)
    }
}
