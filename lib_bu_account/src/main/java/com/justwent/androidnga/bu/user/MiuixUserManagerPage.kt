package com.justwent.androidnga.bu.user

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.justwen.androidnga.ui.compose.miuix.MiuixBottomDialog
import com.justwen.androidnga.ui.compose.miuix.MiuixControlIconButton
import com.justwen.androidnga.ui.compose.miuix.MiuixDialogButtons
import com.justwen.androidnga.ui.compose.miuix.MiuixDialogTitle
import com.justwen.androidnga.ui.compose.miuix.MiuixGroupCard
import com.justwen.androidnga.ui.compose.miuix.MiuixPageContent
import com.justwen.androidnga.ui.compose.miuix.miuixListPadding
import com.justwen.androidnga.module.account.R
import com.justwen.androidnga.ui.compose.miuix.miuixRowClip
import com.justwent.androidnga.bu.UserManager
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import com.justwen.androidnga.ui.compose.miuix.NgaSymbolIcons
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** A single active account per group. Deletion has its own target and confirmation. */
@Composable
internal fun MiuixUserManagerPage(
    page: MiuixPageContent,
    onAddAccount: () -> Unit,
) {
    val scrollState = rememberScrollState()
    val order = rememberAccountReorder(scrollState)
    val displayUsers = order.users
    val displayActiveIndex = order.activeIndex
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
    order.ScrollList(modifier = page.scrollModifier) {
        Spacer(Modifier.size(padding.calculateTopPadding()))
        if (displayUsers.isNotEmpty()) {
            SmallTitle(text = "已登录账号")
            MiuixGroupCard {
                Column(Modifier.selectableGroup()) {
                    displayUsers.forEachIndexed { index, user ->
                        key(user.userId) {
                            val isActive = displayActiveIndex == index
                            Row(
                                Modifier.fillMaxWidth().padding(end = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                BasicComponent(
                                    modifier = Modifier.weight(1f).miuixRowClip().semantics {
                                        role = Role.RadioButton
                                        selected = isActive
                                    },
                                    title = user.mNickName.orEmpty().ifBlank { accountFallback },
                                    summary = "UID ${user.userId}",
                                    onClick = {
                                        val currentIndex = UserManager.getUserList()
                                            .indexOfFirst { it.userId == user.userId }
                                        if (currentIndex >= 0 && UserManager.getActiveIndex() != currentIndex) {
                                            UserManager.setActiveIndex(currentIndex)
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
                                MiuixControlIconButton(onClick = {
                                    pendingRemoval?.cancel()
                                    pendingRemoval = AccountRemovalSession(user.userId, user.cid, user.mNickName.orEmpty())
                                    showRemovalDialog = true
                                }) {
                                    Icon(
                                        imageVector = NgaSymbolIcons.Delete,
                                        contentDescription = stringResource(R.string.miuix_account_delete_title),
                                        tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                                    )
                                }
                                order.Handle(
                                    user.userId,
                                    MiuixTheme.colorScheme.onSurfaceVariantActions,
                                    Modifier.testTag("miuix_account_reorder_${user.userId}"),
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

    MiuixBottomDialog(
        show = showRemovalDialog,
        modifier = Modifier.testTag("miuix_account_remove_dialog"),
        cornerRadius = 32.dp,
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
                        MiuixDialogTitle(
                            text = stringResource(R.string.miuix_account_delete_title),
                            fontWeight = null,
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
                            val currentUsers = UserManager.getUserList()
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
