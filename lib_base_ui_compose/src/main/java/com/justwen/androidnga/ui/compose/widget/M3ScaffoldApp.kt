package com.justwen.androidnga.ui.compose.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.classic.ClassicScaffold
import com.justwen.androidnga.ui.compose.classic.ClassicTopAppBarEx
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors

data class TopAppBarData(
    val title: String,
    val visible: Boolean = true,
    val leadingProgressLabel: String? = null,
) {
    var navigationIconAction: (() -> Unit)? = null
    var navigationIcon: TopAppBarNavigationIcon = TopAppBarNavigationIcon.Back
    var showNavigationIcon: Boolean = true
    var optionMenuData: List<OptionMenuData>? = null
    var customTopBar: @Composable (() -> Unit)? = null
    var elevation: Dp = 4.dp
    var actionEndPadding: Dp = 0.dp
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
fun M3TopAppBarEx(
    topAppBarData: TopAppBarData,
    containerColor: Color = LocalClassicColors.current.toolbarBackground,
    statusBarColor: Color = LocalClassicColors.current.primaryDark,
) {
    ClassicTopAppBarEx(
        topAppBarData = topAppBarData,
        containerColor = containerColor,
        statusBarColor = statusBarColor,
    )
}

@Composable
fun M3ScaffoldApp(
    topAppBarData: TopAppBarData = TopAppBarData("App"),
    fabClick: (() -> Unit)? = null,
    statusBarColor: Color = LocalClassicColors.current.primaryDark,
    consumeNavigationBarPadding: Boolean = true,
    appContent: @Composable (() -> Unit)? = null,
) {
    ClassicScaffold(
        topAppBarData = topAppBarData,
        fabClick = fabClick,
        statusBarColor = statusBarColor,
        consumeNavigationBarPadding = consumeNavigationBarPadding,
        appContent = appContent,
    )
}
