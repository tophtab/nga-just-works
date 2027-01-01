package gov.anzong.androidnga.activity

import android.content.Intent
import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.IntentCompat
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.justwen.androidnga.ui.compose.BaseComposeActivity
import com.justwen.androidnga.ui.compose.miuix.MiuixPageContent
import com.justwen.androidnga.ui.compose.widget.OptionMenuData
import com.justwen.androidnga.ui.compose.widget.TopAppBarData
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.base.util.ToastUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.ui.TabletSplit
import gov.anzong.androidnga.ui.notification.MiuixRecentNotificationScreen
import gov.anzong.androidnga.ui.notification.NotificationEvent
import gov.anzong.androidnga.ui.notification.NotificationViewModel
import gov.anzong.androidnga.ui.notification.RecentNotificationItem
import gov.anzong.androidnga.ui.notification.RecentNotificationScreen
import kotlinx.coroutines.launch
import sp.phone.common.NotificationController
import sp.phone.common.PhoneConfiguration
import sp.phone.common.UserManagerImpl
import sp.phone.mvp.model.entity.RecentReplyInfo
import sp.phone.mvp.model.thread.ArticleNavigation
import sp.phone.param.ParamKey

class RecentNotificationActivity : BaseComposeActivity() {

    override val useMiuixLargeTitle: Boolean get() = false

    override val isNativeSplitTransition: Boolean get() = TabletSplit.ownsPageTransition(this)

    private var activeUserId: String? = null

    private val viewModel: NotificationViewModel by lazy {
        val unreadPids = IntentCompat.getParcelableArrayListExtra(
            intent,
            "unread",
            RecentReplyInfo::class.java,
        )?.mapNotNullTo(LinkedHashSet()) { it.pidStr }.orEmpty()
        ViewModelProvider(
            this,
            viewModelFactory { initializer { NotificationViewModel(initialUnreadPids = unreadPids) } },
        )[NotificationViewModel::class.java]
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        activeUserId = UserManagerImpl.getInstance().userId
        clearUnreadBadge()
        super.onCreate(savedInstanceState)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.events.collect { event ->
                    when (event) {
                        is NotificationEvent.Toast -> {
                            if (event.isError) ToastUtils.error(event.message) else ToastUtils.show(event.message)
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val currentUserId = UserManagerImpl.getInstance().userId
        if (!isFinishing && currentUserId != activeUserId) {
            activeUserId = currentUserId
            clearUnreadBadge()
            viewModel.onAccountChanged()
        }
    }

    private fun clearUnreadBadge() {
        NotificationController.getInstance().clearBadgeForCurrentAccount()
        ContextUtils.getDefaultSharedPreferences().edit {
            putInt(PreferenceKey.KEY_REPLY_COUNT, 0)
        }
    }

    override fun getTopAppBarData(): TopAppBarData =
        TopAppBarData(title = TITLE).apply {
            optionMenuData = getOptionMenuData()
            navigationIconAction = { onBackPressedDispatcher.onBackPressed() }
        }

    override fun getOptionMenuData(): List<OptionMenuData> = listOf(
        OptionMenuData(
            title = getString(R.string.delete_all),
            icon = R.drawable.btn_ic_delete,
            type = OptionMenuData.OPTION_MENU_TYPE_ALWAYS_SHOW,
            action = { viewModel.requestClearAll() },
        ),
    )

    @Composable
    override fun ContentView() {
        val uiState by viewModel.uiState.collectAsState()
        RecentNotificationScreen(
            uiState = uiState,
            onRefresh = { viewModel.load(isRefresh = true) },
            onOpenItem = ::openArticle,
            onConfirmClear = viewModel::confirmClearAll,
            onDismissClear = viewModel::dismissClearAll,
        )
    }

    @Composable
    override fun MiuixContentView(page: MiuixPageContent) {
        val uiState by viewModel.uiState.collectAsState()
        MiuixRecentNotificationScreen(
            page = page,
            uiState = uiState,
            onRefresh = { viewModel.load(isRefresh = true) },
            onOpenItem = ::openArticle,
            onConfirmClear = viewModel::confirmClearAll,
            onDismissClear = viewModel::dismissClearAll,
        )
    }

    private fun openArticle(item: RecentNotificationItem) {
        val tid = item.tidStr.toIntOrNull() ?: return
        val pid = item.pidStr.toIntOrNull() ?: return
        if (tid < 0 || pid < 0 || (tid == 0 && pid == 0)) return
        val param = ArticleNavigation.fullThread(tid, focusPid = pid).apply { title = item.title }
        val intent = Intent(this, PhoneConfiguration.getInstance().articleActivityClass)
            .putExtra(ParamKey.KEY_PARAM, param)
        TabletSplit.preparePageTransition(this, intent)
        startActivity(intent)
    }

    companion object {
        private const val TITLE = "我的被喷"
    }
}
