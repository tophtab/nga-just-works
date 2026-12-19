package com.justwen.androidnga.ui.compose.widget

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.core.view.WindowCompat
import com.justwen.androidnga.ui.compose.miuix.findActivity

data class TopAppBarData(val title: String) {
    var navigationIconAction: (() -> Unit)? = null
    var navigationIcon: TopAppBarNavigationIcon = TopAppBarNavigationIcon.Back
    var showNavigationIcon: Boolean = true
    var optionMenuData: List<OptionMenuData>? = null
    var customTopBar: @Composable (() -> Unit)? = null
}

enum class TopAppBarNavigationIcon(val contentDescription: String) {
    Back("返回"),
    Menu("打开侧边栏"),
}

data class OptionMenuData(
    val title: String? = null,
    val icon: Int? = null,
    val action: (() -> Unit),
    val type: Int = OPTION_MENU_TYPE_HIDDEN
) {
    companion object {
        const val OPTION_MENU_TYPE_HIDDEN = 1
        const val OPTION_MENU_TYPE_ALWAYS_SHOW = 2
    }
}

@Composable
private fun M3OptionActionMenu(optionActions: List<OptionMenuData>? = null) {
    if (optionActions == null) {
        return
    }
    val showItems = optionActions.filter { it.type == OptionMenuData.OPTION_MENU_TYPE_ALWAYS_SHOW }
    val hideItems = optionActions.filter { it.type == OptionMenuData.OPTION_MENU_TYPE_HIDDEN }

    Row(verticalAlignment = Alignment.CenterVertically) {
        showItems.forEach { item ->
            IconButton(onClick = { item.action() }) {
                Icon(
                    painter = painterResource(item.icon!!),
                    contentDescription = item.title,
                    tint = Color.White,
                )
            }
        }
        if (hideItems.isNotEmpty()) {
            var expanded by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "更多选项",
                        tint = Color.White,
                    )
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    hideItems.forEach { item ->
                        DropdownMenuItem(
                            text = { Text(text = item.title.orEmpty()) },
                            onClick = {
                                expanded = false
                                item.action()
                            },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun M3TopAppBarEx(topAppBarData: TopAppBarData) {
    TopAppBar(
        windowInsets = WindowInsets.statusBars,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.primary,
            titleContentColor = Color.White,
            navigationIconContentColor = Color.White,
            actionIconContentColor = Color.White,
        ),
        title = {
            if (topAppBarData.customTopBar == null) {
                Text(text = topAppBarData.title, color = Color.White)
            } else {
                topAppBarData.customTopBar!!.invoke()
            }
        },
        navigationIcon = {
            if (topAppBarData.showNavigationIcon) {
                IconButton(onClick = { topAppBarData.navigationIconAction?.invoke() }) {
                    Icon(
                        imageVector = when (topAppBarData.navigationIcon) {
                            TopAppBarNavigationIcon.Back -> Icons.AutoMirrored.Filled.ArrowBack
                            TopAppBarNavigationIcon.Menu -> Icons.Default.Menu
                        },
                        tint = Color.White,
                        contentDescription = topAppBarData.navigationIcon.contentDescription,
                    )
                }
            }
        },
        actions = {
            M3OptionActionMenu(optionActions = topAppBarData.optionMenuData)
        },
    )
}

@Composable
fun M3ScaffoldApp(
    topAppBarData: TopAppBarData = TopAppBarData("App"),
    fabClick: (() -> Unit)? = null,
    appContent: @Composable (() -> Unit)? = null,
) {
    val colorScheme = MaterialTheme.colorScheme
    val darkIconsForNav = colorScheme.background.luminance() > 0.5f
    val view = LocalView.current
    val activity = remember(view) { view.context.findActivity() }
    SideEffect {
        val window = activity?.window ?: return@SideEffect
        @Suppress("DEPRECATION")
        window.statusBarColor = colorScheme.primary.toArgb()
        @Suppress("DEPRECATION")
        window.navigationBarColor = colorScheme.background.toArgb()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = darkIconsForNav
        }
    }
    Scaffold(
        containerColor = colorScheme.background,
        topBar = {
            M3TopAppBarEx(topAppBarData = topAppBarData)
        },
        floatingActionButton = {
            if (fabClick != null) {
                FloatingActionButton(
                    modifier = Modifier.navigationBarsPadding(),
                    containerColor = colorScheme.primary,
                    contentColor = Color.White,
                    onClick = { fabClick.invoke() },
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Add")
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            appContent?.invoke()
        }
    }
}
