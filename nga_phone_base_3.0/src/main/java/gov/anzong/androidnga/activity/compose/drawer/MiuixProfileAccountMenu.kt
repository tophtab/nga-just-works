package gov.anzong.androidnga.activity.compose.drawer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.justwen.androidnga.ui.compose.miuix.MiuixControlButton
import com.justwen.androidnga.ui.compose.miuix.MiuixControlIconButton
import com.justwen.androidnga.ui.compose.miuix.MiuixControlPopup
import com.justwen.androidnga.ui.compose.miuix.MiuixMenuColumn
import com.justwen.androidnga.ui.compose.miuix.MiuixMenuItem
import com.justwen.androidnga.ui.compose.miuix.MiuixPopupMenu
import com.justwent.androidnga.bu.UserManager
import gov.anzong.androidnga.R
import kotlinx.coroutines.flow.StateFlow
import sp.phone.common.User
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.basic.Text
import com.justwen.androidnga.ui.compose.miuix.NgaSymbolIcons
import com.justwen.androidnga.ui.compose.miuix.glassControlsEnabled
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun MiuixProfileAccountMenu(onLogin: () -> Unit, enabled: Boolean) {
    MiuixAccountMenu(
        accountStates = UserManager.accountState,
        enabled = enabled,
        onSwitch = { _, index -> UserManager.setActiveIndex(index) },
        onLogin = onLogin,
    )
}

/** UI and action lifetime are shared; the caller still owns switching accounts and navigation. */
@Composable
internal fun MiuixAccountMenu(
    accountStates: StateFlow<UserManager.AccountState>,
    enabled: Boolean,
    onSwitch: (UserManager.AccountState, Int) -> Unit,
    onLogin: () -> Unit,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val accountState by accountStates.collectAsStateWithLifecycle()
    val glass = glassControlsEnabled
    val loginLabel = stringResource(R.string.menu_login)
    var started by remember(lifecycle, accountStates, glass) {
        mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    var session by remember(lifecycle, accountStates, glass) { mutableStateOf<AccountMenuSession?>(null) }
    val currentEnabled by rememberUpdatedState(enabled)
    val switchAccount by rememberUpdatedState(onSwitch)
    val login by rememberUpdatedState(onLogin)

    DisposableEffect(lifecycle, accountStates, glass) {
        val observer = LifecycleEventObserver { _, _ ->
            started = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            if (!started) session = null
        }
        lifecycle.addObserver(observer)
        onDispose {
            started = false
            session = null
            lifecycle.removeObserver(observer)
        }
    }
    LaunchedEffect(enabled, accountState) {
        if (!enabled || session?.accountState !== accountState) session = null
    }

    // User.equals is UID-only; the exact StateFlow snapshot also rejects re-login and A→B→A.
    fun isCurrent(snapshot: UserManager.AccountState) = started && currentEnabled &&
        lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) && accountStates.value === snapshot

    fun dispatch(snapshot: UserManager.AccountState, option: Int) {
        if (!isCurrent(snapshot)) return
        if (option == snapshot.users.size) login()
        else if (option != snapshot.activeIndex) switchAccount(snapshot, option)
    }

    val displayedSession = session
    // Switching replaces the keyed profile, and login can leave this screen. Let the glass
    // panel finish first. A removed owner must never dispatch from the popup's onDispose.
    if (displayedSession?.finished == true) {
        LaunchedEffect(displayedSession) {
            if (session === displayedSession) {
                session = null
                displayedSession.selection?.let { dispatch(displayedSession.accountState, it) }
            }
        }
    }
    val available = enabled && started
    val show = available && displayedSession?.open == true && displayedSession.accountState === accountState
    Box {
        if (accountState.users.isEmpty()) {
            val snapshot = accountState
            MiuixControlButton(
                enabled = available,
                onClick = { if (isCurrent(snapshot)) login() },
            ) {
                Text(stringResource(R.string.menu_login))
            }
        } else {
            val snapshot = accountState
            MiuixControlIconButton(
                enabled = available,
                holdDownState = show,
                onClick = {
                    if (isCurrent(snapshot) && session?.open != true && session?.selection == null) {
                        session = AccountMenuSession(snapshot)
                    }
                },
            ) {
                Icon(
                    imageVector = NgaSymbolIcons.Replace,
                    contentDescription = stringResource(R.string.miuix_switch_account),
                    tint = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        MiuixControlPopup(
            show = show,
            popupPositionProvider = MiuixPopupMenu.BelowEndPositionProvider,
            alignment = PopupPositionProvider.Align.TopStart,
            onDismissRequest = { displayedSession?.open = false },
            onDismissFinished = {
                if (glass && displayedSession?.open == false) displayedSession.finished = true
            },
        ) {
            val displayed = displayedSession ?: return@MiuixControlPopup
            val snapshot = displayed.accountState
            val options = accountMenuOptions(snapshot.users, loginLabel)
            key(displayed) {
                MiuixMenuColumn {
                    options.forEachIndexed { option, label ->
                        MiuixMenuItem(
                            text = label, optionSize = options.size, index = option,
                            isSelected = option < snapshot.users.size && option == snapshot.activeIndex,
                            onSelectedIndexChange = {
                                if (session === displayed && displayed.open) {
                                    displayed.open = false
                                    if (glass) displayed.selection = option else dispatch(snapshot, option)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

private class AccountMenuSession(val accountState: UserManager.AccountState) {
    var open by mutableStateOf(true)
    var selection: Int? = null
    var finished by mutableStateOf(false)
}

internal fun accountMenuOptions(users: List<User>, loginLabel: String): List<String> =
    users.map { "切换到 ${accountLabel(it)}" } + loginLabel

internal fun accountLabel(account: User): String {
    val name = account.nickName?.takeIf { it.isNotEmpty() } ?: "UID ${account.userId}"
    return ellipsizeColumns(name, MAX_LABEL_WIDTH)
}

internal fun ellipsizeColumns(text: String, maxColumns: Int): String {
    fun columns(c: Char) = if (c.code >= 0x2E80) 2 else 1
    if (text.sumOf(::columns) <= maxColumns) return text
    val out = StringBuilder()
    var used = 0
    for (c in text) {
        if (used + columns(c) > maxColumns - 1) break
        out.append(c)
        used += columns(c)
    }
    return out.append('…').toString()
}

private const val MAX_LABEL_WIDTH = 20
