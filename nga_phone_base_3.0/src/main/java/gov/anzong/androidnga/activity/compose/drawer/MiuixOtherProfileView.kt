package gov.anzong.androidnga.activity.compose.drawer

import android.app.Activity
import android.content.Intent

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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.rememberAsyncImagePainter

import com.justwen.androidnga.ui.compose.miuix.MiuixNavIcon
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.ProfileActivity
import com.justwent.androidnga.bu.UserManager
import sp.phone.common.User
import sp.phone.util.FunctionUtils
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme


/** ComposeView bridge. Target identity comes from ProfileActivity's already-normalized query. */
internal object MiuixOtherProfileView {
    @JvmStatic
    fun create(activity: ProfileActivity, query: String, intent: Intent): ComposeView {
        val target = MiuixMyProfileTarget(query, intent.getStringExtra("uid"), intent.getStringExtra("username"))
        return ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                NgaMiuixTheme {
                    MiuixMyProfileScreen(onLogin = {}, profileTarget = target)
                }
            }
        }
    }
}

/** Reuses the same controller/session/action fence and detail/layout blocks as the self profile. */
@Composable
internal fun MiuixOtherProfileScreen(
    target: MiuixMyProfileTarget,
    modifier: Modifier = Modifier,
    contentBottomPadding: Dp = 0.dp,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = LocalContext.current.miuixProfileActivity() ?: return
    val currentOwner = { targetViewerOwner() }
    val stateHolder = remember(lifecycleOwner, target.query) {
        mutableStateOf(MiuixMyProfileState(owner = targetViewerOwner(), target = target))
    }
    var inlineEntries by remember(lifecycleOwner, target.query) { mutableStateOf(emptyList<MiuixDrawerEntry>()) }
    val started = remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    val fence = remember(lifecycleOwner, target.query) { MiuixMyProfileActionFence({ stateHolder.value }, currentOwner) }
    val session = remember(lifecycleOwner, target.query) {
        val handler = Handler(Looper.getMainLooper())
        val controller = MiuixMyProfileController(MiuixMyProfileTaskLoader(), target = target) { stateHolder.value = it }
        MiuixMyProfileSession(controller, currentOwner) { work ->
            val runnable = Runnable(work)
            handler.post(runnable)
            MiuixMyProfileCancel { handler.removeCallbacks(runnable) }
        }
    }
    val actions = remember(activity, lifecycleOwner, session, fence) {
        MiuixMyProfileActions(activity, fence, session,
            onEntriesChanged = { inlineEntries = it }, onFeedback = ::showMiuixProfileFeedback,
            launchSignature = { _, _ -> },
        )
    }
    SideEffect {
        fence.onRevoked = actions::revoke
        fence.setHost(active = true, started = started.value)
        session.setActive(true)
    }
    MiuixProfileActionEffects(stateHolder.value, true, started.value, actions::publish)
    DisposableEffect(lifecycleOwner, session, actions, target.query) {
        fence.onRevoked = actions::revoke
        val users = UserManager.getUserListLiveData()
        val activeIndex = UserManager.getActiveIndexLiveData()
        fun syncOwner() {
            val oldKey = stateHolder.value.ownerKey
            fence.revoke()
            session.accountsChanged()
            if (stateHolder.value.ownerKey !== oldKey) inlineEntries = emptyList()
            actions.publish()
        }
        val userObserver = Observer<List<User>> { syncOwner() }
        val indexObserver = Observer<Int> { syncOwner() }
        fun start() {
            val oldKey = stateHolder.value.ownerKey
            started.value = true
            fence.setHost(active = true, started = true)
            session.setActive(true)
            session.start()
            if (stateHolder.value.ownerKey !== oldKey) inlineEntries = emptyList()
            actions.publish()
        }
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    users.observe(lifecycleOwner, userObserver)
                    activeIndex.observe(lifecycleOwner, indexObserver)
                    start()
                }
                Lifecycle.Event.ON_PAUSE -> actions.dismissAi()
                Lifecycle.Event.ON_STOP -> {
                    fence.setHost(active = true, started = false)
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
            fence.dispose(); actions.dispose()
            users.removeObserver(userObserver); activeIndex.removeObserver(indexObserver)
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            session.dispose()
        }
    }
    val state by stateHolder
    val details = state.details
    val owner = state.owner
    val host = activity
    MiuixPage(
        title = details?.name ?: target.username ?: target.uid?.let { "UID $it" }.orEmpty(),
        modifier = modifier,
        navIcon = MiuixNavIcon.Back,
        onNavigationClick = activity::finish,
    ) { page ->
        key(state.ownerKey) {
            val motion = rememberProfileMotion(visible = started.value, ready = details != null)
            LazyColumn(
                modifier = Modifier.fillMaxSize().then(page.scrollModifier),
                state = rememberLazyListState(),
                contentPadding = PaddingValues(start = 12.dp, top = page.padding.calculateTopPadding() + 12.dp,
                    end = 12.dp, bottom = page.padding.calculateBottomPadding() + 12.dp + contentBottomPadding),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "profile-header") {
                    Card(Modifier.fillMaxWidth().then(motion.account)) {
                        BasicComponent(
                            title = details?.name ?: target.username ?: target.uid?.let { "UID $it" } ?: "个人资料",
                            summary = details?.uid?.let { "UID $it" } ?: "正在读取服务器资料",
                            startAction = {
                                val fallback = painterResource(com.justwen.androidnga.module.message.R.drawable.default_avatar)
                                val avatar = remember(details?.avatarUrl, owner?.avatarUrl) {
                                    FunctionUtils.parseAvatarUrl(details?.avatarUrl)
                                }
                                Image(painter = rememberAsyncImagePainter(model = avatar, placeholder = fallback, error = fallback),
                                    contentDescription = null, contentScale = ContentScale.Crop,
                                    modifier = Modifier.padding(end = 16.dp).size(64.dp).clip(CircleShape))
                            },
                        )
                    }
                }
                if (state.loading || state.failed || details == null) {
                    item(key = "load-state") {
                        Card(Modifier.fillMaxWidth().then(motion.account)) {
                            when {
                                state.loading -> BasicComponent(title = "正在读取个人资料", endActions = { InfiniteProgressIndicator() })
                                state.failed -> BasicComponent(title = "个人资料加载失败", summary = "未能读取目标资料，点击重试。", onClick = actions.retry())
                                else -> BasicComponent(title = "个人资料", summary = "正在准备读取服务器资料。")
                            }
                        }
                    }
                }
                if (inlineEntries.isNotEmpty()) item(key = "profile-actions") {
                    Card(Modifier.fillMaxWidth().then(motion.account).animateItem(fadeOutSpec = null)) { MiuixMyProfileActionGrid(inlineEntries) }
                }
                if (details != null) {
                    item(key = "basic-info") { Card(Modifier.fillMaxWidth().then(motion.details)) { MiuixMyProfileInfo(details) } }
                    if (details.adminForums.isNotEmpty()) {
                        item(key = "admin-forums") {
                            Card(Modifier.fillMaxWidth().then(motion.details)) {
                                BasicComponent(title = "管理权限", summary = "在以下版面担任版主")
                                details.adminForums.forEach { forum -> BasicComponent(title = forum.name, summary = "FID ${forum.fid}", onClick = actions.adminAction(forum.fid)) }
                            }
                        }
                    }
                    item(key = "reputation") { Card(Modifier.fillMaxWidth().then(motion.details)) { MiuixMyProfileReputation(details) } }
                    item(key = "signature") {
                        Card(Modifier.fillMaxWidth().then(motion.details)) {
                            Column(Modifier.padding(16.dp)) {
                                Text("签名", style = MiuixTheme.textStyles.body1)
                                Spacer(Modifier.height(8.dp))
                                val lease = if (started.value) fence.capture() else null
                                MiuixMyProfileSignature(details.signature) {
                                    lease != null && fence.current(lease)?.details?.uid == details.uid
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun targetViewerOwner(): MiuixMyProfileOwner? {
    val index = UserManager.getActiveIndexLiveData().value
    val user = MiuixMyProfileOwner.selected(UserManager.getUserListLiveData().value.orEmpty(), index)
    return user?.toMiuixProfileOwner() ?: MiuixMyProfileOwner.anonymous()
}
