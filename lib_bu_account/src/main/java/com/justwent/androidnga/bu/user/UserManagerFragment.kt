package com.justwent.androidnga.bu.user

import android.os.Bundle
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.rememberAsyncImagePainter
import com.justwen.androidnga.base.activity.ARouterConstants
import com.justwen.androidnga.base.router.AppRouter
import com.justwen.androidnga.module.account.R
import com.justwen.androidnga.ui.compose.BaseComposeFragment
import com.justwen.androidnga.ui.compose.classic.ClassicAlertDialog
import com.justwen.androidnga.ui.compose.classic.ClassicDivider
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.miuix.MiuixPageContent
import com.justwent.androidnga.bu.UserManager
import sp.phone.common.User

class UserManagerFragment : BaseComposeFragment() {

    override fun onCreate(savedInstanceState: Bundle?) {
        requireActivity().setTitle("账号管理")
        super.onCreate(savedInstanceState)
    }

    @Composable
    override fun ContentView() {
        val colors = LocalClassicColors.current
        val accountState by UserManager.accountState.collectAsState()
        val userList = accountState.users
        val accountFallback = stringResource(R.string.miuix_account_name_fallback)
        var pendingRemoval by remember { mutableStateOf<AccountRemovalSession?>(null) }
        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner) {
            val observer = object : DefaultLifecycleObserver {
                override fun onStop(owner: LifecycleOwner) {
                    pendingRemoval?.cancel()
                    pendingRemoval = null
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
            pendingRemoval = null
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.windowBackground)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AddAccountItem()
            ClassicDivider(horizontalInset = 0.dp)
            LazyColumn(Modifier.selectableGroup()) {
                items(userList.size) { index ->
                    if (index > 0) ClassicDivider(horizontalInset = 0.dp)
                    val user = userList[index]
                    AccountItem(
                        user = user,
                        index = index,
                        activeIndex = accountState.activeIndex,
                        onRequestDelete = {
                            pendingRemoval?.cancel()
                            pendingRemoval = AccountRemovalSession(user.userId, user.cid, user.mNickName.orEmpty())
                        },
                    )
                }
            }
        }

        pendingRemoval?.let { request ->
            ClassicAlertDialog(
                onDismissRequest = dismissRemoval,
                title = stringResource(R.string.miuix_account_delete_title),
                confirmText = stringResource(R.string.miuix_account_delete_action),
                onConfirm = {
                    val currentUsers = UserManager.getUserList()
                    val currentIndex = request.confirm(currentUsers.map { it.userId }, currentUsers.map { it.cid })
                    if (currentIndex >= 0) UserManager.removeUser(currentIndex)
                    pendingRemoval = null
                },
                dismissText = stringResource(android.R.string.cancel),
                onDismiss = dismissRemoval,
            ) {
                Text(
                    text = stringResource(
                        R.string.miuix_account_delete_message,
                        request.nickname.ifBlank { accountFallback },
                        request.userId,
                    ),
                    color = colors.textPrimary,
                    fontSize = 15.sp,
                )
            }
        }
    }

    @Composable
    override fun MiuixContentView(page: MiuixPageContent) {
        MiuixUserManagerPage(
            page = page,
            onAddAccount = {
                AppRouter.build(ARouterConstants.ACTIVITY_LOGIN).navigation(context)
            },
        )
    }

    @Composable
    private fun AddAccountItem() {
        val colors = LocalClassicColors.current
        Box(
            modifier = Modifier.clickable {
                AppRouter.build(ARouterConstants.ACTIVITY_LOGIN).navigation(context)
            },
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "新增",
                    tint = colors.accent,
                )
                Text(text = "登录新账号", color = colors.textPrimary, fontSize = 16.sp)
            }
        }
    }

    @Composable
    private fun AccountItem(user: User, index: Int, activeIndex: Int, onRequestDelete: () -> Unit) {
        val colors = LocalClassicColors.current
        val selected = activeIndex == index
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(vertical = 4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .selectable(selected = selected, role = Role.RadioButton) {
                        if (activeIndex != index && UserManager.getUserList().getOrNull(index) === user) {
                            UserManager.setActiveIndex(index)
                        }
                    }
                    .weight(1f)
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val avatarPainter: Painter = rememberAsyncImagePainter(
                    model = user.avatarUrl ?: "",
                    error = painterResource(id = R.drawable.drawerdefaulticon),
                    placeholder = painterResource(id = R.drawable.drawerdefaulticon),
                )
                RadioButton(
                    selected = selected,
                    onClick = null,
                    colors = RadioButtonDefaults.colors(
                        selectedColor = colors.accent,
                        unselectedColor = colors.textSecondary,
                    ),
                )
                Image(
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(shape = CircleShape),
                    painter = avatarPainter,
                    contentDescription = null,
                )
                Text(
                    text = user.mNickName.orEmpty(),
                    maxLines = 1,
                    color = colors.textPrimary,
                    fontSize = 15.sp,
                    modifier = Modifier.padding(end = 16.dp),
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            IconButton(onClick = onRequestDelete) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    tint = colors.textSecondary,
                    contentDescription = stringResource(R.string.miuix_account_delete_title),
                )
            }
        }
    }
}
