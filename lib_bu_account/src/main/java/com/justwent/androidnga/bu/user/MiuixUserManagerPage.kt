package com.justwent.androidnga.bu.user

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.justwen.androidnga.ui.compose.miuix.MiuixDialogButtons
import com.justwen.androidnga.ui.compose.miuix.MiuixGroupCard
import com.justwen.androidnga.ui.compose.miuix.MiuixPageContent
import com.justwen.androidnga.ui.compose.miuix.miuixListPadding
import com.justwen.androidnga.module.account.R
import com.justwent.androidnga.bu.UserManager
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.layout.DialogDefaults
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

/** A single active account per group. Deletion has its own target and confirmation. */
@Composable
internal fun MiuixUserManagerPage(
    page: MiuixPageContent,
    onAddAccount: () -> Unit,
) {
    val users by UserManager.getUserListLiveData().observeAsState(emptyList())
    val activeIndex by UserManager.getActiveIndexLiveData().observeAsState()
    val accountFallback = stringResource(R.string.miuix_account_name_fallback)
    var pendingRemoval by remember { mutableStateOf<AccountRemovalSession?>(null) }
    var showRemovalDialog by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) {
                pendingRemoval?.cancel()
                showRemovalDialog = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            pendingRemoval?.cancel()
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
    val dismissRemoval = {
        pendingRemoval?.cancel()
        showRemovalDialog = false
    }
    val padding = miuixListPadding(page.padding)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(page.scrollModifier)
            .verticalScroll(rememberScrollState()),
    ) {
        Spacer(Modifier.size(padding.calculateTopPadding()))
        if (users.isNotEmpty()) {
            SmallTitle(text = "已登录账号")
            MiuixGroupCard {
                Column(Modifier.selectableGroup()) {
                    users.forEachIndexed { index, user ->
                        val isActive = activeIndex == index
                        Row(Modifier.fillMaxWidth().padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            BasicComponent(
                                modifier = Modifier.weight(1f).semantics {
                                    role = Role.RadioButton
                                    selected = isActive
                                },
                                title = user.mNickName.orEmpty().ifBlank { accountFallback },
                                summary = "UID ${user.userId}",
                                onClick = {
                                    if (UserManager.getUserListLiveData().value?.getOrNull(index) === user &&
                                        UserManager.getActiveIndexLiveData().value != index) {
                                        UserManager.setActiveIndex(index)
                                    }
                                },
                                endActions = {
                                    Checkbox(
                                        state = ToggleableState(isActive),
                                        onClick = null,
                                        modifier = Modifier.clearAndSetSemantics { },
                                    )
                                },
                            )
                            IconButton(onClick = {
                                pendingRemoval?.cancel()
                                pendingRemoval = AccountRemovalSession(user.userId, user.cid, user.mNickName.orEmpty())
                                showRemovalDialog = true
                            }) {
                                Icon(
                                    imageVector = MiuixIcons.Delete,
                                    contentDescription = stringResource(R.string.miuix_account_delete_title),
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                                )
                            }
                        }
                    }
                }
            }
        }
        MiuixGroupCard {
            ArrowPreference(title = "登录新账号", onClick = onAddAccount)
        }
        Spacer(Modifier.size(padding.calculateBottomPadding()))
    }

    WindowDialog(
        show = showRemovalDialog,
        modifier = Modifier.testTag("miuix_account_remove_dialog"),
        outsideMargin = DialogDefaults.outsideMargin,
        insideMargin = DpSize(24.dp, 24.dp),
        maxWidth = 640.dp,
        largeScreen = false,
        cornerRadius = 32.dp,
        defaultWindowInsetsPadding = true,
        backgroundColor = MiuixTheme.colorScheme.surface,
        onDismissRequest = dismissRemoval,
        onDismissFinished = {
            if (!showRemovalDialog) pendingRemoval = null
        },
    ) {
        pendingRemoval?.let { request ->
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().heightIn(max = maxHeight)) {
                    Column(
                        Modifier.weight(1f, fill = false)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                    ) {
                        Text(
                            text = stringResource(R.string.miuix_account_delete_title),
                            modifier = Modifier.semantics { heading() },
                            style = MiuixTheme.textStyles.title4,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = stringResource(
                                R.string.miuix_account_delete_message,
                                request.nickname.ifBlank { accountFallback },
                                request.userId,
                            ),
                            style = MiuixTheme.textStyles.body1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    Spacer(Modifier.height(24.dp))
                    MiuixDialogButtons(
                        confirmText = stringResource(R.string.miuix_account_delete_action),
                        dismissText = stringResource(android.R.string.cancel),
                        onDismiss = dismissRemoval,
                        confirmEnabled = showRemovalDialog && request.isOpen,
                        onConfirm = {
                            val currentUsers = UserManager.getUserListLiveData().value.orEmpty()
                            val currentIndex = request.confirm(currentUsers.map { it.userId }, currentUsers.map { it.cid })
                            if (currentIndex >= 0) UserManager.removeUser(currentIndex)
                            showRemovalDialog = false
                        },
                    )
                }
            }
        }
    }
}
