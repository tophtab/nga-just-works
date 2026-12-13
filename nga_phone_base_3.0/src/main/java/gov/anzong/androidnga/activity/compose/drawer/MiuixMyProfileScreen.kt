package gov.anzong.androidnga.activity.compose.drawer

import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.rememberAsyncImagePainter
import com.justwent.androidnga.bu.UserManager
import gov.anzong.androidnga.R
import sp.phone.common.User
import sp.phone.util.FunctionUtils
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Tab content owns its information and direct actions; the Shell keeps global navigation. */
@Composable
internal fun MiuixMyProfileScreen(
    modifier: Modifier = Modifier,
    onLogin: () -> Unit,
    active: Boolean = true,
    contentBottomPadding: Dp = 0.dp,
    profileTarget: MiuixMyProfileTarget? = null,
) {
    if (profileTarget != null) {
        MiuixOtherProfileScreen(profileTarget, modifier, contentBottomPadding)
    } else {
        MiuixMyProfileSelfScreen(modifier, onLogin, active, contentBottomPadding)
    }
}

@Composable
private fun MiuixMyProfileSelfScreen(
    modifier: Modifier = Modifier,
    onLogin: () -> Unit,
    active: Boolean = true,
    contentBottomPadding: Dp = 0.dp,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = LocalContext.current.miuixProfileActivity()
    val currentActive by rememberUpdatedState(active)
    var inlineEntries by remember { mutableStateOf(emptyList<MiuixDrawerEntry>()) }
    val stateHolder = remember(lifecycleOwner) {
        mutableStateOf(MiuixMyProfileState(owner = currentProfileOwner()))
    }
    val started = remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    val fence = remember(lifecycleOwner) { MiuixMyProfileActionFence({ stateHolder.value }, ::currentProfileOwner) }
    val session = remember(lifecycleOwner) {
        val handler = Handler(Looper.getMainLooper())
        val controller = MiuixMyProfileController(MiuixMyProfileTaskLoader()) { stateHolder.value = it }
        MiuixMyProfileSession(controller, ::currentProfileOwner) { work ->
            val runnable = Runnable(work)
            handler.post(runnable)
            MiuixMyProfileCancel { handler.removeCallbacks(runnable) }
        }.also { it.setActive(active) }
    }
    val signTicket = remember(lifecycleOwner) { arrayOfNulls<MiuixMyProfileActionFence.EditTicket>(1) }
    val avatarTicket = remember(lifecycleOwner) { arrayOfNulls<MiuixMyProfileActionFence.EditTicket>(1) }
    val signLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val ticket = signTicket[0]
        signTicket[0] = null
        if (ticket != null && fence.acceptsResult(ticket, result.resultCode, result.data?.getStringExtra("sign") != null)) {
            fence.revoke()
            showMiuixProfileFeedback("签名已提交，正在重新读取资料。")
            session.refreshAfterEdit()
        }
    }
    val avatarLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val ticket = avatarTicket[0]
        avatarTicket[0] = null
        if (ticket != null && fence.acceptsResult(ticket, result.resultCode, result.data?.getStringExtra("avatar") != null)) {
            fence.revoke()
            showMiuixProfileFeedback("头像已提交；若未更新，可能需要重新登录。")
            session.refreshAfterEdit()
        }
    }
    val actions = remember(activity, lifecycleOwner, session, fence) {
        MiuixMyProfileActions(activity, fence, session,
            onEntriesChanged = { inlineEntries = it }, onFeedback = ::showMiuixProfileFeedback,
            launchSignature = { ticket, intent -> signTicket[0] = ticket; signLauncher.launch(intent) },
            launchAvatar = { ticket, intent -> avatarTicket[0] = ticket; avatarLauncher.launch(intent) },
        )
    }
    SideEffect {
        fence.onRevoked = actions::revoke
        fence.setHost(active, started.value)
        session.setActive(active)
    }
    MiuixProfileActionEffects(stateHolder.value, active, started.value, actions::publish, actions::cacheAvatar)
    DisposableEffect(lifecycleOwner, session, actions) {
        fence.onRevoked = actions::revoke
        val users = UserManager.getUserListLiveData()
        val activeIndex = UserManager.getActiveIndexLiveData()
        fun accountsChanged() {
            val previousOwnerKey = stateHolder.value.ownerKey
            fence.revoke() // Invalidate old guarded entries before selection/cancellation.
            session.accountsChanged()
            if (stateHolder.value.ownerKey !== previousOwnerKey) inlineEntries = emptyList()
            actions.publish()
        }
        val userObserver = Observer<List<User>> { accountsChanged() }
        val indexObserver = Observer<Int> { accountsChanged() }
        fun start() {
            started.value = true
            fence.setHost(currentActive, true)
            session.setActive(currentActive)
            session.start()
            actions.publish()
        }
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> start()
                Lifecycle.Event.ON_PAUSE -> actions.dismissAi()
                Lifecycle.Event.ON_STOP -> {
                    fence.setHost(currentActive, false)
                    started.value = false
                    session.stop()
                }
                Lifecycle.Event.ON_DESTROY -> { fence.dispose(); session.dispose() }
                else -> Unit
            }
        }
        users.observe(lifecycleOwner, userObserver)
        activeIndex.observe(lifecycleOwner, indexObserver)
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) start()
        onDispose {
            fence.dispose()
            actions.dispose()
            users.removeObserver(userObserver)
            activeIndex.removeObserver(indexObserver)
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            session.dispose()
            signTicket[0] = null
            avatarTicket[0] = null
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
                            val avatar = remember(details?.avatarUrl, owner?.avatarUrl) {
                                FunctionUtils.parseAvatarUrl(details?.avatarUrl?.takeIf(String::isNotBlank) ?: owner?.avatarUrl)
                            }
                            Image(
                                painter = rememberAsyncImagePainter(model = avatar, placeholder = fallback, error = fallback, fallback = fallback),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.padding(end = 16.dp).size(64.dp).clip(CircleShape),
                            )
                        },
                        endActions = {
                            MiuixProfileAccountMenu(onLogin = onLogin, enabled = active && started.value)
                        },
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
                                state.loading -> BasicComponent(title = "正在读取个人资料", endActions = { InfiniteProgressIndicator() })
                                state.failed -> BasicComponent(
                                    title = "个人资料加载失败",
                                    summary = if (details == null) "未能读取服务器资料，点击重试。"
                                        else "刷新失败，当前显示本次页面已读取的资料。点击重试。",
                                    onClick = actions.retry(),
                                )
                                else -> BasicComponent(title = "个人资料", summary = "正在准备读取服务器资料。")
                            }
                        }
                    }
                }
                if (inlineEntries.isNotEmpty()) {
                    item(key = "profile-actions") {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            MiuixMyProfileActionGrid(inlineEntries)
                        }
                    }
                }
                if (details != null) {
                    item(key = "basic-info") {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            MiuixMyProfileInfo(details)
                        }
                    }
                    if (details.adminForums.isNotEmpty()) {
                        item(key = "admin-forums") {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                BasicComponent(title = "管理权限", summary = "在以下版面担任版主")
                                details.adminForums.forEach { forum ->
                                    BasicComponent(title = forum.name, summary = "FID ${forum.fid}", onClick = actions.adminAction(forum.fid))
                                }
                            }
                        }
                    }
                    item(key = "reputation") {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            MiuixMyProfileReputation(details)
                        }
                    }
                    item(key = "signature") {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp)) {
                                Text("签名", style = MiuixTheme.textStyles.body1)
                                Spacer(Modifier.height(8.dp))
                                // Keep the owner/HTML document mounted; only its navigation lease expires.
                                val lease = if (active && started.value) fence.capture() else null
                                MiuixMyProfileSignature(details.signature) {
                                    active && started.value && lease != null &&
                                        fence.current(lease)?.takeUnless { it.loading } != null
                                }
                            }
                            actions.signatureAction()?.let { edit -> BasicComponent(title = "更改签名", onClick = edit) }
                        }
                    }
                }
            }
        }
    }
}

/** Take the selected entry exactly; never modulo/clamp or read legacy activeUser. */
private fun currentProfileUser(): User? {
    val index = UserManager.getActiveIndexLiveData().value ?: return null
    return MiuixMyProfileOwner.selected(UserManager.getUserListLiveData().value.orEmpty(), index)
}

private fun currentProfileOwner(): MiuixMyProfileOwner? = currentProfileUser()?.toMiuixProfileOwner()
