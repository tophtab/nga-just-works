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
import com.justwen.androidnga.ui.compose.miuix.MiuixPopupMenu
import com.justwent.androidnga.bu.UserManager
import gov.anzong.androidnga.R
import kotlinx.coroutines.flow.StateFlow
import sp.phone.common.User
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.DropdownImpl
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Replace
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowListPopup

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
    var started by remember(lifecycle, accountStates) {
        mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    var session by remember(lifecycle, accountStates) { mutableStateOf<AccountMenuSession?>(null) }
    val currentEnabled by rememberUpdatedState(enabled)
    val switchAccount by rememberUpdatedState(onSwitch)
    val login by rememberUpdatedState(onLogin)

    DisposableEffect(lifecycle, accountStates) {
        val observer = LifecycleEventObserver { _, _ ->
            started = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            if (!started) session?.open = false
        }
        lifecycle.addObserver(observer)
        onDispose {
            started = false
            session?.open = false
            lifecycle.removeObserver(observer)
        }
    }
    LaunchedEffect(enabled, accountState) {
        if (!enabled || session?.accountState !== accountState) session?.open = false
    }

    // User.equals is UID-only; the exact StateFlow snapshot also rejects re-login and A→B→A.
    fun isCurrent(snapshot: UserManager.AccountState) = started && currentEnabled &&
        lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) && accountStates.value === snapshot

    val displayedSession = session
    val available = enabled && started
    val show = available && displayedSession?.open == true && displayedSession.accountState === accountState
    Box {
        if (accountState.users.isEmpty()) {
            val snapshot = accountState
            Button(
                enabled = available,
                onClick = { if (isCurrent(snapshot)) login() },
            ) {
                Text(stringResource(R.string.menu_login))
            }
        } else {
            val snapshot = accountState
            IconButton(
                enabled = available,
                holdDownState = show,
                onClick = { if (isCurrent(snapshot) && session?.open != true) session = AccountMenuSession(snapshot) },
            ) {
                Icon(
                    imageVector = MiuixIcons.Replace,
                    contentDescription = stringResource(R.string.miuix_switch_account),
                    tint = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        WindowListPopup(
            show = show,
            popupPositionProvider = MiuixPopupMenu.BelowEndPositionProvider,
            alignment = PopupPositionProvider.Align.TopStart,
            onDismissRequest = { displayedSession?.open = false },
        ) {
            val displayed = displayedSession ?: return@WindowListPopup
            val snapshot = displayed.accountState
            val options = snapshot.users.map { "切换到 ${accountLabel(it)}" } + "登录账号"
            key(displayed) {
                ListPopupColumn {
                    options.forEachIndexed { option, label ->
                        DropdownImpl(
                            text = label, optionSize = options.size, index = option,
                            isSelected = option < snapshot.users.size && option == snapshot.activeIndex,
                            onSelectedIndexChange = {
                                if (session === displayed && displayed.open) {
                                    displayed.open = false
                                    if (isCurrent(snapshot)) {
                                        if (option == options.lastIndex) login()
                                        else if (option != snapshot.activeIndex) switchAccount(snapshot, option)
                                    }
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
}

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
