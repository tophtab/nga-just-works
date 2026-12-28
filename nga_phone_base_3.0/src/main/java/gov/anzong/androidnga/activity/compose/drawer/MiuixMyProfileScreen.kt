package gov.anzong.androidnga.activity.compose.drawer

import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.justwen.androidnga.ui.compose.miuix.MiuixNavIcon
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.miuixRowClip
import com.justwent.androidnga.bu.UserManager
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.ToastUtils
import gov.anzong.androidnga.ui.profile.ProfileSignatureBody
import gov.anzong.androidnga.ui.reader.body.rememberMiuixPostBodyTokens
import sp.phone.util.FunctionUtils
import top.yukonga.miuix.kmp.basic.BasicComponent
import com.justwen.androidnga.ui.compose.miuix.MiuixButtonSurface
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Unified Miuix profile screen for both self tab/page and other-user profile routes. */
@Composable
internal fun MiuixMyProfileScreen(
    modifier: Modifier = Modifier,
    onLogin: () -> Unit,
    active: Boolean = true,
    contentBottomPadding: Dp = 0.dp,
    profileTarget: MiuixMyProfileTarget? = null,
    showAccountMenu: Boolean = true,
    customLoader: MiuixMyProfileLoader? = null,
) {
    val isOther = profileTarget != null
    val effectiveActive = if (isOther) true else active
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = LocalContext.current.miuixProfileActivity()
    if (isOther && activity == null) return

    val currentActive by rememberUpdatedState(effectiveActive)
    val readOwner: () -> MiuixMyProfileOwner? = remember(isOther) {
        { currentProfileOwner(fallbackAnonymous = isOther) }
    }
    var inlineEntries by remember(lifecycleOwner, profileTarget?.query) {
        mutableStateOf(emptyList<MiuixDrawerEntry>())
    }
    val stateHolder = remember(lifecycleOwner, profileTarget?.query) {
        mutableStateOf(MiuixMyProfileState(owner = readOwner(), target = profileTarget))
    }
    val started = remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    val fence = remember(lifecycleOwner, profileTarget?.query) {
        MiuixMyProfileActionFence({ stateHolder.value }, readOwner)
    }
    val session = remember(lifecycleOwner, profileTarget?.query, customLoader) {
        val handler = Handler(Looper.getMainLooper())
        val controller = MiuixMyProfileController(customLoader ?: MiuixMyProfileTaskLoader(), target = profileTarget) {
            stateHolder.value = it
        }
        MiuixMyProfileSession(controller, readOwner) { work ->
            val runnable = Runnable(work)
            handler.post(runnable)
            MiuixMyProfileCancel { handler.removeCallbacks(runnable) }
        }.also { if (!isOther) it.setActive(effectiveActive) }
    }
    val signTicket = remember(lifecycleOwner) { arrayOfNulls<MiuixMyProfileActionFence.EditTicket>(1) }
    val signLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val ticket = signTicket[0]
        signTicket[0] = null
        if (ticket != null && fence.acceptsResult(ticket, result.resultCode, result.data?.getStringExtra("sign") != null)) {
            fence.revoke()
            showMiuixProfileFeedback("签名已提交，正在重新读取资料。")
            session.refreshAfterEdit()
        }
    }
    val actions = remember(activity, lifecycleOwner, session, fence, isOther) {
        MiuixMyProfileActions(
            activity = activity,
            fence = fence,
            session = session,
            onEntriesChanged = { inlineEntries = it },
            onFeedback = ::showMiuixProfileFeedback,
            launchSignature = { ticket, intent ->
                if (!isOther) {
                    signTicket[0] = ticket
                    signLauncher.launch(intent)
                }
            },
        )
    }

    SideEffect {
        fence.onRevoked = actions::revoke
        fence.setHost(effectiveActive, started.value)
        session.setActive(effectiveActive)
    }
    MiuixProfileActionEffects(
        state = stateHolder.value,
        active = effectiveActive,
        started = started.value,
        publish = actions::publish,
        cacheAvatar = if (isOther) ({}) else actions::cacheAvatar,
    )

    DisposableEffect(lifecycleOwner, session, actions, profileTarget?.query) {
        fence.onRevoked = actions::revoke
        fun syncAccounts() {
            val previousOwnerKey = stateHolder.value.ownerKey
            fence.revoke()
            session.accountsChanged()
            if (stateHolder.value.ownerKey !== previousOwnerKey) inlineEntries = emptyList()
            actions.publish()
        }
        val accountSubscription = UserManager.observeAccountChanges(
            owner = lifecycleOwner,
            onActiveIndexChanged = { syncAccounts() },
            onUserListChanged = { syncAccounts() },
        )
        fun start() {
            val previousOwnerKey = stateHolder.value.ownerKey
            started.value = true
            fence.setHost(currentActive, true)
            session.setActive(currentActive)
            session.start()
            if (isOther && stateHolder.value.ownerKey !== previousOwnerKey) inlineEntries = emptyList()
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
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) start()
        onDispose {
            fence.dispose()
            actions.dispose()
            accountSubscription.close()
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            session.dispose()
            signTicket[0] = null
        }
    }

    val state by stateHolder
    val renderBody: @Composable (Modifier, PaddingValues) -> Unit = { listModifier, padding ->
        MiuixProfileContentList(
            state = state,
            target = profileTarget,
            visible = effectiveActive && started.value,
            showAccountMenu = showAccountMenu,
            inlineEntries = inlineEntries,
            actions = actions,
            fence = fence,
            onLogin = onLogin,
            modifier = listModifier,
            contentPadding = padding,
        )
    }

    if (profileTarget != null) {
        val pageTitle = state.details?.name ?: profileTarget.username ?: profileTarget.uid?.let { "UID $it" }.orEmpty()
        MiuixPage(
            title = pageTitle,
            modifier = modifier,
            navIcon = MiuixNavIcon.Back,
            onNavigationClick = { activity?.finish() },
        ) { page ->
            renderBody(
                Modifier.fillMaxSize().then(page.scrollModifier),
                PaddingValues(
                    start = 12.dp,
                    top = page.padding.calculateTopPadding() + 12.dp,
                    end = 12.dp,
                    bottom = page.padding.calculateBottomPadding() + 12.dp + contentBottomPadding,
                ),
            )
        }
    } else {
        renderBody(
            modifier.fillMaxSize(),
            PaddingValues(
                start = 12.dp,
                top = 12.dp + LocalMiuixHomeContentTopPadding.current,
                end = 12.dp,
                bottom = 12.dp + contentBottomPadding,
            ),
        )
    }
}

@Composable
private fun MiuixProfileContentList(
    state: MiuixMyProfileState,
    target: MiuixMyProfileTarget?,
    visible: Boolean,
    showAccountMenu: Boolean,
    inlineEntries: List<MiuixDrawerEntry>,
    actions: MiuixMyProfileActions,
    fence: MiuixMyProfileActionFence,
    onLogin: () -> Unit,
    modifier: Modifier,
    contentPadding: PaddingValues,
) {
    val owner = state.owner
    val details = state.details
    val isOther = target != null
    key(state.ownerKey) {
        val motion = rememberProfileMotion(visible = visible, ready = details != null)
        LazyColumn(
            modifier = modifier,
            state = rememberLazyListState(),
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = if (isOther) "profile-header" else "account") {
                Card(Modifier.fillMaxWidth().then(motion.account)) {
                    val title = if (isOther) {
                        details?.name ?: target.username ?: target.uid?.let { "UID $it" } ?: "个人资料"
                    } else {
                        details?.name ?: owner?.name ?: "未登录"
                    }
                    val summary = if (isOther) {
                        details?.uid?.let { "UID $it" } ?: "正在读取服务器资料"
                    } else {
                        owner?.let { "UID ${it.uid}" }.orEmpty()
                    }
                    BasicComponent(
                        title = title,
                        summary = summary,
                        startAction = {
                            val fallbackRes = if (!isOther && owner == null) {
                                R.drawable.drawerdefaulticon
                            } else {
                                com.justwen.androidnga.module.message.R.drawable.default_avatar
                            }
                            val fallback = painterResource(fallbackRes)
                            val avatar = remember(details?.avatarUrl, owner?.avatarUrl, isOther) {
                                val raw = if (isOther) details?.avatarUrl else details?.avatarUrl?.takeIf(String::isNotBlank) ?: owner?.avatarUrl
                                FunctionUtils.parseAvatarUrl(raw)
                            }
                            AsyncImage(
                                model = avatar,
                                placeholder = fallback,
                                error = fallback,
                                fallback = fallback,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.padding(end = 16.dp).size(64.dp).clip(CircleShape),
                            )
                        },
                        endActions = {
                            if (!isOther && showAccountMenu) {
                                MiuixButtonSurface(onGray = false) {
                                    MiuixProfileAccountMenu(onLogin = onLogin, enabled = visible)
                                }
                            }
                        },
                    )
                }
            }
            if (!isOther && owner == null) {
                item(key = "guest") {
                    Card(Modifier.fillMaxWidth().then(motion.account)) {
                        BasicComponent(title = "个人资料", summary = "登录后可在这里查看账号资料。")
                    }
                }
                return@LazyColumn
            }
            if (state.loading || state.failed || (isOther && details == null)) {
                item(key = "load-state") {
                    Card(Modifier.fillMaxWidth().then(motion.account)) {
                        when {
                            state.loading -> BasicComponent(title = "正在读取个人资料", endActions = { InfiniteProgressIndicator() })
                            state.failed -> BasicComponent(
                                title = "个人资料加载失败",
                                summary = when {
                                    isOther -> "未能读取目标资料，点击重试。"
                                    details == null -> "未能读取服务器资料，点击重试。"
                                    else -> "刷新失败，当前显示本次页面已读取的资料。点击重试。"
                                },
                                onClick = actions.retry(),
                            )
                            else -> BasicComponent(title = "个人资料", summary = "正在准备读取服务器资料。")
                        }
                    }
                }
            }
            if (inlineEntries.isNotEmpty()) {
                item(key = "profile-actions") {
                    Card(Modifier.fillMaxWidth().then(motion.account).animateItem(fadeOutSpec = null)) {
                        MiuixButtonSurface(onGray = false) { MiuixMyProfileActionGrid(inlineEntries) }
                    }
                }
            }
            if (details != null) {
                item(key = "basic-info") { Card(Modifier.fillMaxWidth().then(motion.details)) { MiuixMyProfileInfo(details) } }
                if (details.adminForums.isNotEmpty()) {
                    item(key = "admin-forums") {
                        Card(Modifier.fillMaxWidth().then(motion.details)) {
                            BasicComponent(title = "管理权限", summary = "在以下版面担任版主")
                            details.adminForums.forEach { forum ->
                                BasicComponent(
                                    title = forum.name, summary = "FID ${forum.fid}",
                                    modifier = Modifier.miuixRowClip(), onClick = actions.adminAction(forum.fid),
                                )
                            }
                        }
                    }
                }
                item(key = "reputation") { Card(Modifier.fillMaxWidth().then(motion.details)) { MiuixMyProfileReputation(details) } }
                item(key = "signature") {
                    Card(Modifier.fillMaxWidth().then(motion.details)) {
                        Column(Modifier.padding(16.dp)) {
                            Text("签名", style = MiuixTheme.textStyles.body1)
                            Spacer(Modifier.height(8.dp))
                            val lease = if (visible) fence.capture() else null
                            MiuixMyProfileSignature(details.signature) {
                                if (isOther) {
                                    lease != null && fence.current(lease)?.details?.uid == details.uid
                                } else {
                                    visible && lease != null && fence.current(lease)?.takeUnless { it.loading } != null
                                }
                            }
                        }
                        if (!isOther) {
                            actions.signatureAction()?.let { edit ->
                                BasicComponent(title = "更改签名", modifier = Modifier.miuixRowClip(), onClick = edit)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun currentProfileOwner(fallbackAnonymous: Boolean): MiuixMyProfileOwner? {
    val selected = MiuixMyProfileOwner.selected(UserManager.getUserList(), UserManager.getActiveIndex())
        ?.toMiuixProfileOwner()
    return if (fallbackAnonymous) selected ?: MiuixMyProfileOwner.anonymous() else selected
}

@Composable
internal fun MiuixMyProfileSignature(signature: String, canNavigate: () -> Boolean) {
    val isDark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
    val tokens = rememberMiuixPostBodyTokens(fontSizeSp = 14f, isDark = isDark)
    val borderColor = colorResource(R.color.miuix_divider_line)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .padding(8.dp),
    ) {
        ProfileSignatureBody(signature = signature, tokens = tokens, canNavigate = canNavigate)
    }
}

@Composable
internal fun MiuixProfileActionEffects(
    state: MiuixMyProfileState,
    active: Boolean,
    started: Boolean,
    publish: () -> Unit,
    cacheAvatar: () -> Unit = {},
) {
    SideEffect(state, active, started) {
        if (active && started) {
            publish()
            cacheAvatar()
        }
    }
}

internal fun showMiuixProfileFeedback(message: String?) = emitMiuixProfileFeedback(message, ToastUtils::show)

internal fun emitMiuixProfileFeedback(message: String?, show: (String) -> Unit) {
    if (!message.isNullOrBlank()) show(message)
}

internal class MiuixProfileRevealState {
    private var started = false
    var completed = false
        private set

    fun needsAnimation(): Boolean = !completed
    fun startIfNeeded(): Boolean {
        if (completed || started) return false
        started = true
        return true
    }
    fun finish() { started = true; completed = true }
    fun clear() { started = false; completed = false }
}

internal class ProfileMotion(val account: Modifier, val details: Modifier)

@Composable
internal fun rememberProfileMotion(visible: Boolean, ready: Boolean): ProfileMotion {
    val account = remember { Animatable(if (visible) 0f else 1f) }
    val details = remember { Animatable(if (visible && ready) 0f else 1f) }
    var accountShown by remember { mutableStateOf(false) }
    val reveal = remember { MiuixProfileRevealState() }
    LaunchedEffect(visible) {
        if (!visible) {
            account.snapTo(1f)
            return@LaunchedEffect
        }
        if (!accountShown) {
            account.snapTo(0f)
            account.animateTo(1f, tween(230, easing = LinearOutSlowInEasing))
            accountShown = true
        }
    }
    LaunchedEffect(visible, ready) {
        if (!ready) {
            reveal.clear()
            details.snapTo(1f)
            return@LaunchedEffect
        }
        if (!visible || !reveal.needsAnimation()) return@LaunchedEffect
        if (reveal.startIfNeeded()) details.snapTo(0f)
        details.animateTo(1f, tween(280, easing = LinearOutSlowInEasing))
        reveal.finish()
    }
    return remember(account, details) {
        ProfileMotion(
            account = Modifier.graphicsLayer {
                val t = account.value
                alpha = 0.50f + 0.50f * t
                translationY = 6.dp.toPx() * (1f - t)
            },
            details = Modifier.graphicsLayer {
                val t = details.value
                alpha = 0.18f + 0.82f * t
                translationY = 10.dp.toPx() * (1f - t)
            },
        )
    }
}
