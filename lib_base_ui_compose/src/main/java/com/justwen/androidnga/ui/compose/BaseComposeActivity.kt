package com.justwen.androidnga.ui.compose

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeOwner
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeState
import com.justwen.androidnga.ui.compose.miuix.MiuixPageBox
import com.justwen.androidnga.ui.compose.miuix.MiuixPageContent
import com.justwen.androidnga.ui.compose.miuix.MiuixScaffoldApp
import com.justwen.androidnga.ui.compose.miuix.MiuixTransitions
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle
import com.justwen.androidnga.ui.compose.miuix.PredictiveBack
import com.justwen.androidnga.ui.compose.theme.AppM3Theme
import com.justwen.androidnga.ui.compose.widget.M3ScaffoldApp
import com.justwen.androidnga.ui.compose.widget.OptionMenuData
import com.justwen.androidnga.ui.compose.widget.TopAppBarData

@Composable
internal fun NgaComposePage(
    isMiuixStyle: Boolean,
    topAppBarData: TopAppBarData,
    fabClick: (() -> Unit)? = null,
    largeTitle: Boolean = true,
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
        AppM3Theme {
            M3ScaffoldApp(
                topAppBarData = topAppBarData,
                fabClick = fabClick,
                appContent = classicContent,
            )
        }
    }
}

abstract class BaseComposeActivity : FragmentActivity(), MiuixChromeOwner {

    override val miuixChrome = MiuixChromeState()

    final override var isMiuixStyle: Boolean = false
        private set

    /** Controls whether the Miuix top bar uses a collapsible large title or a compact bar. */
    open val useMiuixLargeTitle: Boolean
        get() = true

    override fun onCreate(savedInstanceState: Bundle?) {
        isMiuixStyle = NgaUiStyle.isMiuix()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        PredictiveBack.install(this)
        if (isMiuixStyle) {
            MiuixTransitions.apply(this)
        }
        buildContentView()
    }

    override fun onResume() {
        super.onResume()
        if (!isFinishing && !NgaUiStyle.appearanceExitInProgress && isMiuixStyle != NgaUiStyle.isMiuix()) {
            recreate()
        }
    }

    fun buildContentView() {
        setContent {
            NgaComposePage(
                isMiuixStyle = isMiuixStyle,
                topAppBarData = getTopAppBarData(),
                fabClick = getFabClickAction(),
                largeTitle = useMiuixLargeTitle,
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
