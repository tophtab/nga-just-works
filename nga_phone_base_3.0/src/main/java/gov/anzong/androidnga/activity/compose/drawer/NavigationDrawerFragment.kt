package gov.anzong.androidnga.activity.compose.drawer

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DrawerDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import coil.compose.rememberAsyncImagePainter
import com.justwen.androidnga.ui.compose.BaseComposeFragment
import com.justwen.androidnga.ui.compose.classic.ClassicDimens
import com.justwen.androidnga.ui.compose.classic.ClassicDivider
import com.justwen.androidnga.ui.compose.classic.ClassicShapes
import com.justwen.androidnga.ui.compose.classic.ClassicTextStyles
import com.justwen.androidnga.ui.compose.classic.ClassicTheme
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.expressive.ExpressiveShapes
import com.justwen.androidnga.ui.compose.expressive.isExpressiveComposition
import com.justwen.androidnga.ui.compose.miuix.isMiuixHost
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Info
import com.justwen.androidnga.ui.compose.widget.M3ScaffoldApp
import com.justwen.androidnga.ui.compose.widget.OptionMenuData
import com.justwen.androidnga.ui.compose.widget.TopAppBarData
import com.justwen.androidnga.ui.compose.widget.TopAppBarNavigationIcon
import com.justwent.androidnga.bu.UserManager
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.compose.board.ForumBoardView
import gov.anzong.androidnga.activity.compose.board.ForumBoardViewModel
import kotlinx.coroutines.launch
import sp.phone.common.User

class NavigationDrawerFragment : BaseComposeFragment() {

    private val viewModel: NavigationDrawerViewModel by lazy {
        ViewModelProvider(this).get(NavigationDrawerViewModel::class.java)
    }

    // ForumBoardViewModel is an app-wide object (its constructor is private). lifecycle >= 2.9
    // refuses to reflectively create ViewModels without a public no-arg constructor, so the
    // singleton is used directly, as every other caller already does.
    private val forumBoardViewModel: ForumBoardViewModel = ForumBoardViewModel

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        return ComposeView(inflater.context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                if (isMiuixHost(activity)) {
                    MiuixHome()
                } else {
                    ClassicTheme {
                        NavigationDrawerView()
                    }
                }
            }
        }
    }

    @Composable
    private fun MiuixHome() {
        val activity = requireActivity()
        val accountState by UserManager.accountState.collectAsState()
        val users = accountState.users
        val notificationCount by sp.phone.common.NotificationController.getInstance()
            .unreadReplyCount.collectAsState()
        // Accounts logged in on this device have no avatar until their profile is fetched.
        // Wait until after the first frame draws so cold start does not initialize Retrofit/OkHttp.
        LaunchedEffect(users.map { it.userId to it.avatarUrl }) {
            withFrameNanos { }
            DrawerAvatarLoader.loadMissing()
        }
        MiuixHomeScreen(
            title = activity.title.toString(),
            menu = getOptionMenuData(includeSettings = false),
            forumBoardViewModel = forumBoardViewModel,
            entries = listOf(
                MiuixDrawerEntry("设置", MiuixIcons.Info) { viewModel.startSettingsPage(activity) },
            ),
            onNotifications = { viewModel.startNotificationActivity(activity) },
            notificationCount = notificationCount,
            onLogin = { viewModel.startLoginPage(activity) },
        )
    }

    private fun getTopAppBarData(navigationIconAction: (() -> Unit)? = null): TopAppBarData {
        val topAppBarData = TopAppBarData(title = activity?.title.toString())
        topAppBarData.navigationIconAction = navigationIconAction
        topAppBarData.navigationIcon = TopAppBarNavigationIcon.Menu
        topAppBarData.optionMenuData = getOptionMenuData()
        topAppBarData.actionEndPadding = 4.dp
        return topAppBarData
    }

    private fun getOptionMenuData(includeSettings: Boolean = true): List<OptionMenuData> {
        val result = arrayListOf(
            OptionMenuData(title = "搜索用户", action = {
                viewModel.startSearchActivity(requireActivity())
            }, type = OptionMenuData.OPTION_MENU_TYPE_ALWAYS_SHOW, icon = R.drawable.btn_ic_search),
            OptionMenuData(title = "我的主题", action = {
                viewModel.startPostPage(requireContext(), false)
            }),
            OptionMenuData(title = "我的回复", action = {
                viewModel.startPostPage(requireContext(), true)
            }),
            OptionMenuData(title = "我的缓存", action = {
                viewModel.startCacheTopicPage(requireContext())
            }),
            OptionMenuData(title = "短消息", action = {
                viewModel.startMessagePage(requireContext())
            }),
            OptionMenuData(title = "收藏夹", action = {
                viewModel.startFavoriteTopicPage(requireContext())
            }),
        )
        if (includeSettings) result.add(OptionMenuData(title = "设置", action = {
                viewModel.startSettingsPage(requireActivity())
            }))
        return result
    }

    @Composable
    fun UserAvatarView(user: User? = null, userCount: Int = 0) {
        val expressive = isExpressiveComposition
        val headerContentColor = if (expressive) MaterialTheme.colorScheme.onPrimaryContainer else Color.White
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.clickable() {
                if (userCount > 0) {
                    viewModel.startProfilePage(requireActivity(), user!!)
                } else {
                    viewModel.startLoginPage(requireActivity())
                }
            },
        ) {

            val avatarPainter: Painter
            val avatarColorFilter: ColorFilter?
            if (user?.avatarUrl?.isNotEmpty() == true) {
                avatarPainter = rememberAsyncImagePainter(
                    model = user.avatarUrl,
                    placeholder = painterResource(id = R.drawable.drawerdefaulticon),
                )
                avatarColorFilter = null
            } else {
                avatarPainter = painterResource(id = R.drawable.drawerdefaulticon)
                avatarColorFilter = ColorFilter.tint(headerContentColor)
            }
            Image(
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(width = if (expressive) 60.dp else 55.dp, height = if (expressive) 60.dp else 55.dp)
                    .clip(shape = ClassicShapes.pill),
                painter = avatarPainter,
                colorFilter = avatarColorFilter,
                contentDescription = ""
            )

            val msg: String
            val subMsg: String
            if (userCount > 1) {
                msg = "已登录${userCount}个账户，点击切换"
                subMsg = "当前：${user?.nickName}(${user?.userId})"
            } else if (userCount == 1) {
                msg = "已登录${userCount}个账户"
                subMsg = "当前：${user?.nickName}(${user?.userId})"
            } else {
                msg = "未登录"
                subMsg = "点击下面的登录账号登录"
            }
            Text(
                text = msg,
                modifier = Modifier
                    .padding(top = ClassicDimens.spaceSM)
                    .then(
                        if (userCount > 1) Modifier.clickable { UserManager.toggleUser(true) }
                        else Modifier
                    ),
                color = headerContentColor,
                style = if (expressive) MaterialTheme.typography.titleSmall else ClassicTextStyles.subtitle,
            )
            Text(
                text = subMsg,
                maxLines = 2,
                modifier = Modifier.padding(top = 6.dp),
                color = headerContentColor.copy(alpha = if (expressive) 0.85f else 1f),
                style = if (expressive) MaterialTheme.typography.bodySmall else ClassicTextStyles.subtitle,
            )
        }
    }


    @Composable
    fun UserHeaderView(isPersistent: Boolean = false) {
        val expressive = isExpressiveComposition
        val headerContentColor = if (expressive) MaterialTheme.colorScheme.onPrimaryContainer else Color.White
        val accountState by UserManager.accountState.collectAsState()
        val activeIndex = accountState.activeIndex
        val userList = accountState.users
        val userCount = userList.size
        LaunchedEffect(userList.map { it.userId to it.avatarUrl }) {
            withFrameNanos { }
            DrawerAvatarLoader.loadMissing()
        }

        ClassicUserHeaderFrame(isPersistent = isPersistent) {
            AnimatedContent(
                targetState = activeIndex,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp),
            ) { index ->
                Box(modifier = Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp)) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        if (userCount > 0) {
                            val user = userList[index % userCount]
                            UserAvatarView(user, userCount)
                        } else {
                            UserAvatarView()
                        }
                    }
                }
            }

            if (userCount > 1) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
                    IconButton(
                        modifier = Modifier
                            .padding(end = 16.dp),
                        onClick = {
                            UserManager.toggleUser(true)
                        }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_action_next_item),
                            tint = headerContentColor,
                            contentDescription = ""
                        )
                    }
                }
            }
        }

    }

    @Composable
    fun NavigationItem(
        label: String,
        iconId: Int? = null,
        onClick: (() -> Unit)? = null,
        extra: String? = null
    ) {
        val colors = LocalClassicColors.current
        val expressive = isExpressiveComposition
        if (expressive && iconId == null && onClick == null) {
            Text(
                text = label,
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 6.dp),
            )
            return
        }
        NavigationDrawerItem(
            label = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = label,
                        color = colors.textPrimary,
                        style = if (expressive) MaterialTheme.typography.titleSmall else ClassicTextStyles.itemTitleMedium,
                        modifier = Modifier.alignByBaseline(),
                    )
                    if (extra != null) {
                        if (expressive) {
                            Box(
                                modifier = Modifier
                                    .padding(start = ClassicDimens.spaceSM)
                                    .clip(ExpressiveShapes.pill)
                                    .background(MaterialTheme.colorScheme.errorContainer)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = extra,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        } else {
                            Text(
                                text = extra,
                                color = Color.Red,
                                style = ClassicTextStyles.sectionHeader,
                                modifier = Modifier
                                    .alignByBaseline()
                                    .padding(start = ClassicDimens.spaceSM),
                            )
                        }
                    }
                }
            },
            icon = {
                if (iconId != null) {
                    Box(
                        modifier = Modifier.padding(
                            start = if (expressive) 4.dp else ClassicDimens.spaceSM,
                            end = if (expressive) 8.dp else ClassicDimens.spaceLG,
                        ),
                    ) {
                        Icon(
                            modifier = Modifier.size(if (expressive) 22.dp else 26.dp),
                            painter = painterResource(iconId),
                            tint = if (expressive) MaterialTheme.colorScheme.onSurfaceVariant else colors.textPrimary,
                            contentDescription = "",
                        )
                    }
                }
            },
            selected = false,
            shape = if (expressive) ExpressiveShapes.pill else ClassicShapes.pill,
            modifier = if (expressive) Modifier.padding(horizontal = 12.dp, vertical = 2.dp) else Modifier,
            colors = NavigationDrawerItemDefaults.colors(
                unselectedContainerColor = Color.Transparent,
            ),
            onClick = { onClick?.invoke() },
        )
    }

    @Composable
    fun NavigationDrawerView() {
        val scope = rememberCoroutineScope()
        val drawerGestureState = remember { HomeDrawerGestureState() }
        val colors = LocalClassicColors.current
        val expressive = isExpressiveComposition
        HomeNavigationDrawer(
            drawerWidth = if (expressive) 300.dp else 280.dp,
            gestureState = drawerGestureState,
            drawerContent = { drawerState, isPersistent ->
                val drawerVisible by remember(drawerState, isPersistent) {
                    derivedStateOf { isPersistent || drawerState.isVisible }
                }
                var drawerActivated by remember { mutableStateOf(false) }
                if (drawerVisible) drawerActivated = true
                if (!drawerActivated) {
                    Box(Modifier.fillMaxSize())
                    return@HomeNavigationDrawer
                }
                val baseInsets = DrawerDefaults.windowInsets.exclude(WindowInsets.navigationBars)
                val drawerSurfaceColor = if (expressive) MaterialTheme.colorScheme.surfaceContainerLow else colors.rowPrimary
                ModalDrawerSheet(
                    drawerShape = if (isPersistent) RectangleShape else if (expressive) ExpressiveShapes.drawer else DrawerDefaults.shape,
                    drawerContainerColor = if (expressive) drawerSurfaceColor else Color.Transparent,
                    modifier = Modifier.fillMaxWidth(),
                    windowInsets = if (isPersistent) {
                        baseInsets.exclude(WindowInsets.statusBars)
                    } else {
                        baseInsets
                    },
                ) {
                    Column(
                        modifier = Modifier
                            .background(drawerSurfaceColor)
                            .fillMaxHeight()
                            .navigationBarsPadding()
                    ) {
                        UserHeaderView(isPersistent = isPersistent)
                        if (!expressive) ClassicDivider()
                        NavigationItem(label = "论坛功能")
                        NavigationItem(
                            label = "登录账号",
                            iconId = R.drawable.ic_login,
                            onClick = {
                                viewModel.startLoginPage(requireActivity())
                            })
                        NavigationItem(
                            label = "添加版面ID",
                            iconId = R.drawable.ic_action_add_to_queue,
                            onClick = { viewModel.showAddBoardDialog(this@NavigationDrawerFragment) })
                        NavigationItem(
                            label = "由URL读取",
                            iconId = R.drawable.ic_action_forward,
                            onClick = { viewModel.forwardWithUrl(this@NavigationDrawerFragment) })
                        NavigationItem(
                            label = "清理收藏板块",
                            iconId = R.drawable.ic_action_warning,
                            onClick = { viewModel.showClearFavoriteBoards(this@NavigationDrawerFragment) })

                        val replyCount by sp.phone.common.NotificationController.getInstance()
                            .unreadReplyCount.collectAsState()
                        val extra = if (replyCount > 0) replyCount.toString() else null
                        NavigationItem(
                            label = "最近被喷",
                            iconId = R.drawable.ic_action_gun,
                            onClick = { viewModel.startNotificationActivity(requireActivity()) },
                            extra = extra
                        )
                        Spacer(modifier = Modifier.weight(1f))
                    }

                }
            },
        ) { drawerState, isPersistent ->
            M3ScaffoldApp(
                topAppBarData = getTopAppBarData(navigationIconAction = {
                    scope.launch {
                        drawerState.open()
                    }
                }).apply { showNavigationIcon = !isPersistent },
                statusBarColor = if (expressive) colors.primaryDark else colors.primary,
                consumeNavigationBarPadding = true,
            ) {
                ForumBoardView(
                    forumBoardViewModel = forumBoardViewModel,
                    pagerModifier = Modifier.onGloballyPositioned {
                        drawerGestureState.pagerBounds = it.boundsInRoot()
                    }.semantics {
                        this[ClassicHomePagerObservationKey] = {
                            ClassicHomePagerObservation(
                                settledPage = drawerGestureState.settledPage,
                                isScrollInProgress = !drawerGestureState.pagerSettled,
                            )
                        }
                    },
                    onPagerInteractionChanged = {
                        drawerGestureState.settledPage = it?.settledPage ?: -1
                        drawerGestureState.pagerSettled = it?.isScrollInProgress == false
                    },
                    onFavoriteReorderActiveChanged = {
                        drawerGestureState.favoriteReorderActive = it
                    },
                )
            }
        }
    }


}

/** Shared only with frame tests; account state and avatar loading remain in UserHeaderView. */
@Composable
internal fun ClassicUserHeaderFrame(
    isPersistent: Boolean = false,
    content: @Composable () -> Unit,
) {
    if (isExpressiveComposition) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (isPersistent) Modifier.statusBarsPadding() else Modifier)
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.primaryContainer)
                .height(160.dp),
        ) {
            content()
        }
        return
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(LocalClassicColors.current.primary)
            .then(if (isPersistent) Modifier.statusBarsPadding() else Modifier)
            .height(160.dp)
    ) {
        content()
    }
}
