package gov.anzong.androidnga.activity.compose.drawer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.justwent.androidnga.bu.UserManager
import gov.anzong.androidnga.R
import com.justwen.androidnga.ui.compose.miuix.MiuixPopupMenu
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

/** The self-profile card is the only Miuix account-menu anchor. */
@Composable
internal fun MiuixProfileAccountMenu(onLogin: () -> Unit, enabled: Boolean) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val users by UserManager.getUserListLiveData().observeAsState(emptyList())
    val activeIndex by UserManager.getActiveIndexLiveData().observeAsState(0)
    // A retained popup click must not apply its old index to a replaced account list.
    fun current() = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            && UserManager.getUserList() == users && UserManager.getActiveIndex() == activeIndex
    MiuixProfileAccountMenu(
        users = users,
        activeIndex = activeIndex,
        enabled = enabled,
        onSwitch = { option -> if (current()) UserManager.setActiveIndex(option) },
        onLogin = { if (current()) onLogin() },
    )
}

/** Parameter-only rendering seam; it does not load profile data or own account persistence. */
@Composable
internal fun MiuixProfileAccountMenu(
    users: List<User>,
    activeIndex: Int,
    enabled: Boolean,
    onSwitch: (Int) -> Unit,
    onLogin: () -> Unit,
) {
    var open by remember(users, activeIndex, enabled) { mutableStateOf(false) }
    val currentEnabled by rememberUpdatedState(enabled)
    val currentUsers by rememberUpdatedState(users)
    val currentIndex by rememberUpdatedState(activeIndex)
    val switchAccount by rememberUpdatedState(onSwitch)
    val login by rememberUpdatedState(onLogin)
    val index = activeIndex.coerceAtLeast(0) % users.size.coerceAtLeast(1)
    Box {
        if (users.isEmpty()) {
            Button(
                enabled = enabled,
                onClick = { if (currentEnabled && currentUsers.isEmpty()) login() },
            ) {
                Text(stringResource(R.string.menu_login))
            }
        } else {
            IconButton(enabled = enabled, onClick = { open = true }) {
                Icon(
                    imageVector = MiuixIcons.Replace,
                    contentDescription = "切换账号",
                    tint = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        WindowListPopup(
            show = open && enabled && users.isNotEmpty(),
            popupPositionProvider = MiuixPopupMenu.BelowEndPositionProvider,
            alignment = PopupPositionProvider.Align.TopStart,
            onDismissRequest = { open = false },
        ) {
            val options = users.map { "切换到 ${accountLabel(it)}" } + "登录账号"
            ListPopupColumn {
                options.forEachIndexed { option, label ->
                    DropdownImpl(
                        text = label, optionSize = options.size, index = option,
                        isSelected = option < users.size && option == index,
                        onSelectedIndexChange = {
                            open = false
                            if (currentEnabled && currentUsers == users && currentIndex == activeIndex) {
                                if (option == options.lastIndex) login()
                                else if (option != index) switchAccount(option)
                            }
                        },
                    )
                }
            }
        }
    }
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
