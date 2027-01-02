package gov.anzong.androidnga.activity.compose.drawer

import android.os.Handler
import android.os.Looper
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.justwen.androidnga.ui.compose.miuix.MiuixAction
import com.justwen.androidnga.ui.compose.miuix.MiuixActions
import com.justwen.androidnga.ui.compose.miuix.MiuixNavIcon
import gov.anzong.androidnga.activity.compose.drawer.MiuixMyProfileActionFence.Action
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.miuixRowClip
import com.justwent.androidnga.bu.UserManager
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.ToastUtils
import gov.anzong.androidnga.ui.profile.ProfileSignatureBody
import gov.anzong.androidnga.ui.reader.body.rememberMiuixPostBodyTokens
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
    onBack: (() -> Unit)? = null,
    profileStyle: MiuixProfileStyle = MiuixProfileStyle.Classic,
    onProfileLink: ((MiuixProfileLink) -> Unit)? = null,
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
        val controller = MiuixMyProfileController(
            customLoader ?: MiuixMyProfileTaskLoader(scope = lifecycleOwner.lifecycleScope),
            target = profileTarget,
        ) {
            stateHolder.value = it
        }
        // Seed the very first composition from the account cache, never from disk or network here.
        if (!isOther) controller.select(readOwner())
        MiuixMyProfileSession(controller, readOwner) { work ->
            val runnable = Runnable(work)
            handler.post(runnable)
            MiuixMyProfileCancel { handler.removeCallbacks(runnable) }
        }.also { if (!isOther) it.setActive(effectiveActive) }
    }
    val state by stateHolder
    val editor = rememberSignatureEditor(state)
    val currentEditor by rememberUpdatedState(editor)
    val actions = remember(activity, lifecycleOwner, session, fence, isOther) {
        MiuixMyProfileActions(
            activity = activity,
            fence = fence,
            session = session,
            onEntriesChanged = { inlineEntries = it },
            onFeedback = ::showMiuixProfileFeedback,
            editSignature = { ticket -> currentEditor.open(ticket, state.details?.signature.orEmpty()) },
        )
    }

    SideEffect {
        fence.onRevoked = actions::revoke
        fence.setHost(effectiveActive, started.value)
        if (!effectiveActive) editor.clear() else if (started.value) editor.restoreTicket(fence)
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
            if (stateHolder.value.ownerKey !== previousOwnerKey) inlineEntries = emptyList()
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
        }
    }

    editor.ticket?.takeIf { effectiveActive && it.lease.ownerKey === state.ownerKey }?.let { ticket ->
        MiuixSignatureEditSheet(
            editor = editor,
            uid = ticket.lease.owner.uid,
            canSubmit = { fence.canSubmitSignature(ticket) },
            onSaved = {
                if (fence.acceptEdit(ticket, Action.SIGNATURE)) {
                    fence.revoke()
                    showMiuixProfileFeedback("签名已提交，正在重新读取资料。")
                    session.refreshAfterEdit()
                }
            },
            onDismissFinished = { if (editor.ticket === ticket && !editor.show) editor.clear() },
        )
    }
    val isSelfDetail = !isOther && onBack != null
    val refresh = inlineEntries.firstOrNull { it.action == Action.REFRESH }
    val renderBody: @Composable (Modifier, PaddingValues) -> Unit = { listModifier, padding ->
        MiuixProfileContentList(
            state = state,
            visible = effectiveActive && started.value,
            profileStyle = profileStyle,
            onProfileLink = onProfileLink,
            selfDetail = isSelfDetail,
            inlineEntries = inlineEntries,
            actions = actions,
            fence = fence,
            onLogin = onLogin,
            modifier = listModifier,
            contentPadding = padding,
        )
    }

    if (profileTarget != null || isSelfDetail) {
        val pageTitle = if (isSelfDetail) "资料详情" else state.details?.name ?: profileTarget?.username
            ?: profileTarget?.uid?.let { "UID $it" }.orEmpty()
        MiuixPage(
            title = pageTitle,
            modifier = modifier,
            navIcon = MiuixNavIcon.Back,
            largeTitle = !isSelfDetail,
            captureContentForBlur = !isSelfDetail,
            onNavigationClick = onBack ?: activity?.let { it::finish },
            actions = {
                if (isSelfDetail && refresh != null) {
                    MiuixActions(listOf(MiuixAction(refresh.title, icon = refresh.icon, alwaysShow = true, onClick = refresh.onClick)))
                }
            },
        ) { page ->
            val bottom = page.padding.calculateBottomPadding()
            val safeBottom = if (isSelfDetail) maxOf(bottom, WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()) else bottom
            renderBody(
                Modifier.fillMaxSize().then(page.scrollModifier),
                PaddingValues(
                    start = 12.dp,
                    top = page.padding.calculateTopPadding() + 12.dp,
                    end = 12.dp,
                    bottom = safeBottom + 12.dp + contentBottomPadding,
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
    visible: Boolean,
    profileStyle: MiuixProfileStyle,
    onProfileLink: ((MiuixProfileLink) -> Unit)?,
    selfDetail: Boolean,
    inlineEntries: List<MiuixDrawerEntry>,
    actions: MiuixMyProfileActions,
    fence: MiuixMyProfileActionFence,
    onLogin: () -> Unit,
    modifier: Modifier,
    contentPadding: PaddingValues,
) {
    val owner = state.owner
    val details = state.details
    val isOther = state.target != null
    val home = !isOther && !selfDetail && owner != null && onProfileLink != null
    val grouped = home && profileStyle == MiuixProfileStyle.Grouped
    val avatar = inlineEntries.firstOrNull { it.action == Action.AVATAR }
    val tools = remember(inlineEntries, isOther, selfDetail, home) {
        when {
            home -> emptyList()
            isOther -> inlineEntries
            else -> inlineEntries.filterNot { it.action == Action.AVATAR || (selfDetail && it.action == Action.REFRESH) }
        }
    }
    key(state.ownerKey, grouped) {
        val motion = if (isOther) rememberProfileMotion(visible, details != null) else ProfileMotion(Modifier, Modifier)
        val openLink = fence.bindHomeLinks(state, onProfileLink)
        LazyColumn(
            modifier = modifier,
            state = rememberLazyListState(),
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = if (isOther) "profile-header" else "account") {
                Card(Modifier.fillMaxWidth().then(motion.account)) {
                    ProfileHeader(state, !selfDetail, visible, onLogin, avatar?.onClick, grouped || selfDetail)
                    if (grouped) ProfileStats(details) else if (home) ProfileShortcuts(openLink)
                }
            }
            if (!isOther && owner == null) {
                item(key = "guest") {
                    Card(Modifier.fillMaxWidth().then(motion.account)) {
                        BasicComponent(title = "个人资料", summary = "登录后可在这里查看账号资料。")
                    }
                }
                if (!selfDetail && onProfileLink != null) {
                    profileGroup(null, listOf(MiuixProfileLink.Cache), openLink)
                }
                return@LazyColumn
            }
            if (home) profileLinks(grouped, openLink)
            if (state.failed || (isOther && (state.loading || details == null))) {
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
            if (grouped) return@LazyColumn
            profileTools(tools, motion)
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
                        Column(Modifier.padding(horizontal = 16.dp).padding(top = if (isOther) 16.dp else 4.dp, bottom = 16.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("签名", style = MiuixTheme.textStyles.body1, modifier = Modifier.weight(1f))
                                if (!isOther) {
                                    // Keep the preloaded header the same size when the pager grants edit access.
                                    val edit = if (visible) actions.signatureAction() else null
                                    Box(
                                        modifier = Modifier.heightIn(min = 48.dp).miuixRowClip()
                                            .clickable(enabled = edit != null, role = Role.Button) { edit?.invoke() },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text("更改签名", style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.primary)
                                    }
                                }
                            }
                            if (isOther) Spacer(Modifier.height(8.dp))
                            val lease = if (visible) fence.capture() else null
                            MiuixMyProfileSignature(details.signature) {
                                if (isOther) {
                                    lease != null && fence.current(lease)?.details?.uid == details.uid
                                } else {
                                    visible && lease != null && fence.current(lease)?.takeUnless { it.loading } != null
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.profileTools(entries: List<MiuixDrawerEntry>, motion: ProfileMotion) {
    if (entries.isEmpty()) return
    item(key = "profile-actions") {
        Card(Modifier.fillMaxWidth().then(motion.account)) {
            MiuixButtonSurface(onGray = false) { MiuixMyProfileActionGrid(entries) }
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
