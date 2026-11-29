package gov.anzong.androidnga.activity.compose.drawer

import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.rememberAsyncImagePainter
import com.justwent.androidnga.bu.UserManager
import gov.anzong.androidnga.R
import sp.phone.common.User
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text

import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Tab content only. Its host owns navigation, toolbar, theme and system insets. */
@Composable
internal fun MiuixMyProfileScreen(
    modifier: Modifier = Modifier,
    onAccountMenu: () -> Unit,

    active: Boolean = true,
    contentBottomPadding: Dp = 0.dp,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentActive by rememberUpdatedState(active)
    val stateHolder = remember(lifecycleOwner) {
        mutableStateOf(MiuixMyProfileState(owner = currentProfileOwner()))
    }
    val session = remember(lifecycleOwner) {
        val handler = Handler(Looper.getMainLooper())
        val controller = MiuixMyProfileController(MiuixMyProfileTaskLoader()) { stateHolder.value = it }
        MiuixMyProfileSession(controller, ::currentProfileOwner) { work ->
            val runnable = Runnable(work)
            handler.post(runnable)
            MiuixMyProfileCancel { handler.removeCallbacks(runnable) }
        }.also { it.setActive(active) }
    }
    SideEffect { session.setActive(active) }
    DisposableEffect(lifecycleOwner, session) {
        val users = UserManager.getUserListLiveData()
        val activeIndex = UserManager.getActiveIndexLiveData()
        // Observe notifications, not Compose structural equality: User and the List can be
        // mutated in place, and active-index is emitted before legacy activeUser is assigned.
        val userObserver = Observer<List<User>> { session.accountsChanged() }
        val indexObserver = Observer<Int> { session.accountsChanged() }
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    session.setActive(currentActive)
                    session.start()
                }
                Lifecycle.Event.ON_STOP -> session.stop()
                Lifecycle.Event.ON_DESTROY -> session.dispose()
                else -> Unit
            }
        }
        users.observe(lifecycleOwner, userObserver)
        activeIndex.observe(lifecycleOwner, indexObserver)
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            session.setActive(currentActive)
            session.start()
        }
        onDispose {
            users.removeObserver(userObserver)
            activeIndex.removeObserver(indexObserver)
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            session.dispose()
        }
    }

    val state by stateHolder
    val owner = state.owner
    val details = state.details
    key(state.ownerKey) {
        val scrollState = rememberLazyListState()
        LazyColumn(
            modifier = modifier.fillMaxSize(),
            state = scrollState,
            contentPadding = PaddingValues(start = 12.dp, top = 12.dp + LocalMiuixHomeContentTopPadding.current,
                end = 12.dp, bottom = 12.dp + contentBottomPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "account") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent(
                        title = details?.name ?: owner?.name ?: "未登录",
                        summary = owner?.let { "UID ${it.uid}" }.orEmpty(),
                        startAction = {
                            val fallback = if (owner == null) painterResource(R.drawable.drawerdefaulticon)
                                else painterResource(com.justwen.androidnga.module.message.R.drawable.default_avatar)
                            Image(
                                painter = rememberAsyncImagePainter(
                                    model = details?.avatarUrl?.takeIf(String::isNotBlank) ?: owner?.avatarUrl,
                                    placeholder = fallback,
                                    error = fallback,
                                    fallback = fallback,
                                ),
                                // The whole identity row has one account-menu action, including
                                // both avatar and name; neither silently routes to ProfileActivity.
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.padding(end = 16.dp).size(64.dp).clip(CircleShape),
                            )
                        },
                        onClick = onAccountMenu,
                    )
                }
            }
            if (owner == null) {
                item(key = "guest") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        BasicComponent(title = "个人资料", summary = "登录后可在这里查看账号资料。")
                    }
                }
            } else {
                if (state.loading || state.failed || details == null) {
                    item(key = "load-state") {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            when {
                                state.loading -> BasicComponent(
                                    title = "正在读取个人资料",
                                    endActions = { InfiniteProgressIndicator() },
                                )
                                state.failed -> BasicComponent(
                                    title = "个人资料加载失败",
                                    summary = if (details == null) "未能读取服务器资料，点击重试。"
                                        else "刷新失败，当前显示本次页面已读取的资料。点击重试。",
                                    onClick = session::refresh,
                                )
                                else -> BasicComponent(title = "个人资料", summary = "正在准备读取服务器资料。")
                            }
                        }
                    }
                }
                if (details != null) {
                    item(key = "basic-info") {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            BasicComponent(title = "用户组", summary = details.group)
                            BasicComponent(title = "发帖数", summary = details.postCount)
                            BasicComponent(title = "注册时间", summary = details.registeredAt)
                            BasicComponent(title = "威望", summary = details.fame)
                            BasicComponent(title = "账号状态", summary = details.status)
                            details.ipLocation?.takeIf(String::isNotBlank)?.let {
                                BasicComponent(title = "IP 属地", summary = it)
                            }
                        }
                    }
                    item(key = "signature") {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp)) {
                                Text("签名", style = MiuixTheme.textStyles.body1)
                                Spacer(Modifier.height(8.dp))
                                // Text only: signature markup cannot execute scripts or trigger
                                // mutations. Full formatting/editing remains in the complete page.
                                Text(
                                    text = details.signature,
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    maxLines = 6,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

            }
        }
    }
}

/** Take the selected list entry exactly; do not modulo/clamp or read legacy activeUser. */
private fun currentProfileUser(): User? {
    val index = UserManager.getActiveIndexLiveData().value ?: return null
    return MiuixMyProfileOwner.selected(UserManager.getUserListLiveData().value.orEmpty(), index)
}

private fun currentProfileOwner(): MiuixMyProfileOwner? = currentProfileUser()?.toMiuixProfileOwner()
