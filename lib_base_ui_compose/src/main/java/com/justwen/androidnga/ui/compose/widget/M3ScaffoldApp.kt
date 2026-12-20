package com.justwen.androidnga.ui.compose.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.justwen.androidnga.ui.compose.classic.ClassicScaffold
import com.justwen.androidnga.ui.compose.classic.ClassicTopAppBarEx
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors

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
fun M3TopAppBarEx(
    topAppBarData: TopAppBarData,
    containerColor: Color = LocalClassicColors.current.primary,
) {
    ClassicTopAppBarEx(
        topAppBarData = topAppBarData,
        containerColor = containerColor,
    )
}

@Composable
fun M3ScaffoldApp(
    topAppBarData: TopAppBarData = TopAppBarData("App"),
    fabClick: (() -> Unit)? = null,
    appContent: @Composable (() -> Unit)? = null,
) {
    ClassicScaffold(
        topAppBarData = topAppBarData,
        fabClick = fabClick,
        appContent = appContent,
    )
}
