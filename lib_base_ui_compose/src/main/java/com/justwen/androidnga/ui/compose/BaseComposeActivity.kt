package com.justwen.androidnga.ui.compose

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.base.router.ServiceRegistry
import com.justwen.androidnga.base.service.api.IThemeManagerService
import com.justwen.androidnga.ui.compose.classic.ClassicColors
import com.justwen.androidnga.ui.compose.classic.ClassicScaffold
import com.justwen.androidnga.ui.compose.classic.ClassicTheme
import com.justwen.androidnga.ui.compose.classic.EdgeSwipeBackHelper
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.classic.classicColorsFor
import com.justwen.androidnga.ui.compose.expressive.expressiveColorsFor
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeOwner
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeState
import com.justwen.androidnga.ui.compose.miuix.MiuixPageBox
import com.justwen.androidnga.ui.compose.miuix.MiuixPageContent
import com.justwen.androidnga.ui.compose.miuix.MiuixScaffoldApp
import com.justwen.androidnga.ui.compose.miuix.MiuixTransitions
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle
import com.justwen.androidnga.ui.compose.miuix.PredictiveBack
import com.justwen.androidnga.ui.compose.widget.OptionMenuData
import com.justwen.androidnga.ui.compose.widget.TopAppBarData

@Composable
internal fun NgaComposePage(
    isMiuixStyle: Boolean,
    topAppBarData: TopAppBarData,
    fabClick: (() -> Unit)? = null,
    largeTitle: Boolean = true,
    classicContainerColor: (ClassicColors) -> Color = { it.rowPrimary },
    miuixContent: @Composable (MiuixPageContent) -> Unit,
    classicContent: @Composable () -> Unit,
) {
    if (isMiuixStyle) {
        NgaMiuixTheme {
            MiuixScaffoldApp(
                topAppBarData = topAppBarData,
                fabClick = fabClick,
                largeTitle = largeTitle,
                content = miuixContent,
            )
        }
    } else {
        ClassicTheme {
            ClassicScaffold(
                topAppBarData = topAppBarData,
                fabClick = fabClick,
                containerColor = classicContainerColor(LocalClassicColors.current),
                appContent = classicContent,
            )
        }
    }
}

abstract class BaseComposeActivity : FragmentActivity(), MiuixChromeOwner {

    override val miuixChrome = MiuixChromeState()

    final override var isMiuixStyle: Boolean = false
        private set

    final override var isExpressiveStyle: Boolean = false
        private set

    private var edgeSwipeBackHelper: EdgeSwipeBackHelper? = null

    /** Controls whether the Miuix top bar uses a collapsible large title or a compact bar. */
    open val useMiuixLargeTitle: Boolean
        get() = true

    /** Controls whether 3-button-nav edge swipe-back is enabled in Classic mode. */
    open val enableClassicSwipeBack: Boolean
        get() = true

    /** Controls whether native split-screen embedding owns page transitions for this Activity. */
    open val isNativeSplitTransition: Boolean
        get() = false

    override fun onCreate(savedInstanceState: Bundle?) {
        isMiuixStyle = NgaUiStyle.isMiuix()
        isExpressiveStyle = NgaUiStyle.isExpressive()
        ServiceRegistry.getOrNull<IThemeManagerService>()?.getTheme()?.takeIf { it != 0 }?.let(::setTheme)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        PredictiveBack.install(this)
        val nativeSplit = isMiuixStyle && isNativeSplitTransition
        edgeSwipeBackHelper = EdgeSwipeBackHelper.createIfEnabled(
            activity = this,
            isMiuixStyle = isMiuixStyle,
            nativeSplitTransition = nativeSplit,
            swipeBackEnabled = enableClassicSwipeBack,
        )
        if (isMiuixStyle && !nativeSplit) {
            MiuixTransitions.apply(this, edgeSwipeBackHelper == null)
        }
        buildContentView()
    }

    override fun onPostCreate(savedInstanceState: Bundle?) {
        super.onPostCreate(savedInstanceState)
        edgeSwipeBackHelper?.onPostCreate(resolveContainerBackgroundArgb())
    }

    override fun onResume() {
        super.onResume()
        if (!isFinishing &&
            !NgaUiStyle.appearanceExitInProgress &&
            (isMiuixStyle != NgaUiStyle.isMiuix() || isExpressiveStyle != NgaUiStyle.isExpressive())
        ) {
            recreate()
            return
        }
        edgeSwipeBackHelper?.setContentBackgroundColor(resolveContainerBackgroundArgb())
    }

    private fun resolveContainerBackgroundArgb(): Int {
        val tm = ServiceRegistry.getOrNull<IThemeManagerService>()
        val isDark = tm?.isNightMode() == true
        if (isMiuixStyle) {
            return if (isDark) 0xFF000000.toInt() else 0xFFF7F7F7.toInt()
        }
        val colors = if (isExpressiveStyle) {
            expressiveColorsFor(
                context = this,
                darkTheme = isDark,
                presetKey = tm?.getExpressiveColorScheme(),
                dynamicColor = tm?.isExpressiveDynamicColor() == true,
            )
        } else {
            classicColorsFor(
                darkTheme = isDark,
                themeIndex = tm?.getThemeIndex() ?: 2,
            )
        }
        return classicContainerColor(colors).toArgb()
    }

    open fun classicContainerColor(colors: ClassicColors): Color =
        if (isExpressiveStyle) colors.windowBackground else colors.rowPrimary

    fun buildContentView() {
        setContent {
            NgaComposePage(
                isMiuixStyle = isMiuixStyle,
                topAppBarData = getTopAppBarData(),
                fabClick = getFabClickAction(),
                largeTitle = useMiuixLargeTitle,
                classicContainerColor = ::classicContainerColor,
                miuixContent = { MiuixContentView(it) },
                classicContent = { ContentView() },
            )
        }
    }

    open fun getTopAppBarData(): TopAppBarData {
        val topAppBarData = TopAppBarData(title = title.toString())
        topAppBarData.optionMenuData = getOptionMenuData()
        topAppBarData.navigationIconAction = { finish() }
        return topAppBarData
    }

    open fun getOptionMenuData(): List<OptionMenuData>? = null

    open fun getFabClickAction(): (() -> Unit)? = null

    @Composable
    abstract fun ContentView()

    /**
     * Content of the Miuix appearance. Screens override it with Miuix components; the default
     * places the classic content below the Miuix top app bar so a screen is never left without
     * a usable page.
     */
    @Composable
    open fun MiuixContentView(page: MiuixPageContent) {
        MiuixPageBox(page.padding) {
            ContentView()
        }
    }
}
