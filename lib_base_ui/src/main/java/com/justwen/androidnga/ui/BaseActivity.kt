package com.justwen.androidnga.ui

import android.content.res.Configuration
import android.os.Bundle
import android.util.TypedValue
import android.view.MenuItem
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.justwen.androidnga.base.router.ServiceRegistry
import com.justwen.androidnga.base.service.api.IThemeManagerService
import com.justwen.androidnga.ui.compose.classic.EdgeSwipeBackHelper
import com.justwen.androidnga.ui.compose.expressive.expressiveViewShell
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeOwner
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeState
import com.justwen.androidnga.ui.compose.miuix.MiuixTransitions
import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle
import com.justwen.androidnga.ui.compose.miuix.PredictiveBack
import com.justwen.androidnga.ui.compose.miuix.miuixViewShell
import com.justwen.androidnga.ui.compose.miuix.recreateIfAppearanceChanged

abstract class BaseActivity : AppCompatActivity(), MiuixChromeOwner {

    protected var mNaviBarHeight: Int = 0

    final override val miuixChrome = MiuixChromeState()

    final override var isMiuixStyle: Boolean = false
        private set

    final override var isExpressiveStyle: Boolean = false
        private set

    private var edgeSwipeBackHelper: EdgeSwipeBackHelper? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        isMiuixStyle = NgaUiStyle.isMiuix()
        isExpressiveStyle = NgaUiStyle.isExpressive()
        initTheme()
        super.onCreate(savedInstanceState)
        // Before initHandleBackEvent, so that callback keeps running first.
        PredictiveBack.install(this)
        edgeSwipeBackHelper = EdgeSwipeBackHelper.createIfEnabled(
            activity = this,
            isMiuixStyle = isMiuixStyle,
        )
        if (isMiuixStyle) {
            MiuixTransitions.apply(this, edgeSwipeBackHelper == null)
        }
        initContentView()
        initHandleBackEvent()
        initEdgeToEdge()
        initStatusBar()
        initNavigationBar()
    }

    override fun onPostCreate(savedInstanceState: Bundle?) {
        super.onPostCreate(savedInstanceState)
        edgeSwipeBackHelper?.onPostCreate(resolveWindowBackgroundColor())
    }

    private fun initHandleBackEvent() {
        val callback = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                isEnabled = onHandleBackEvent()
                if (!isEnabled) {
                    onBackPressedDispatcher.onBackPressed()
                    isEnabled = true
                }
            }
        }
        onBackPressedDispatcher.addCallback(this, callback)
    }

    protected fun onHandleBackEvent(): Boolean {
        return false
    }

    private fun initStatusBar() {
        val decorView = window.decorView
        val controller = WindowCompat.getInsetsController(window, decorView)
        controller.isAppearanceLightStatusBars = false
    }

    private fun resolveWindowBackgroundColor(): Int {
        val background = TypedValue()
        theme.resolveAttribute(android.R.attr.colorBackground, background, true)
        return if (background.resourceId != 0) {
            ContextCompat.getColor(this, background.resourceId)
        } else {
            background.data
        }
    }

    private fun initNavigationBar() {
        val lightNavigationBars =
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) !=
                Configuration.UI_MODE_NIGHT_YES
        configureNavigationBar(
            window = window,
            backgroundColor = resolveWindowBackgroundColor(),
            lightNavigationBars = lightNavigationBars,
            applyDecorBackground = edgeSwipeBackHelper == null,
        )
    }

    private fun initEdgeToEdge() {
        enableEdgeToEdge()
        // Miuix and Expressive pages pad the system bars inside their own Compose shell.
        if (!isMiuixStyle && !isExpressiveStyle) {
            attachClassicEdgeToEdgeInsets(
                activity = this,
                statusBarColorProvider = { getPrimaryColor() },
                onNavigationBarInsetChanged = { mNaviBarHeight = it },
            )
        }
    }

    private fun getPrimaryColor(): Int {
        val typedValue = TypedValue()
        theme.resolveAttribute(androidx.appcompat.R.attr.colorPrimary, typedValue, true)
        return typedValue.data
    }

    protected fun createToolbarTemplateView(contentId: Int = R.id.main_content): View {
        val isNight = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val popupThemeRes = if (isNight) {
            androidx.appcompat.R.style.ThemeOverlay_AppCompat_Dark
        } else {
            androidx.appcompat.R.style.ThemeOverlay_AppCompat_Light
        }
        return buildToolbarTemplateView(
            context = this,
            contentId = contentId,
            appBarThemeOverlayRes = androidx.appcompat.R.style.ThemeOverlay_AppCompat_Dark_ActionBar,
            toolbarPopupThemeRes = popupThemeRes,
        )
    }

    open fun initContentView() {
        val classic = createToolbarTemplateView(R.id.main_content)
        if (isMiuixStyle) {
            setContentView(miuixViewShell(this, classic, classic.findViewById(R.id.main_content)))
            return
        }
        if (isExpressiveStyle) {
            setContentView(expressiveViewShell(this, classic, classic.findViewById(R.id.main_content)))
            return
        }
        setContentView(classic)
        setupToolbar()
    }

    override fun onTitleChanged(title: CharSequence?, color: Int) {
        super.onTitleChanged(title, color)
        miuixChrome.updateTitle(title)
    }

    override fun invalidateOptionsMenu() {
        super.invalidateOptionsMenu()
        miuixChrome.invalidateMenu()
    }

    override fun onResume() {
        super.onResume()
        // The appearance may have been switched on another screen; rebuild with the new one.
        recreateIfAppearanceChanged()
    }

    open fun setupToolbar(toolbar: Toolbar = findViewById(R.id.toolbar)) {
        setupClassicToolbar(toolbar, isModernChromeActive = isMiuixStyle || isExpressiveStyle)
    }

    private fun initTheme() {
        val themeManager = ServiceRegistry.get<IThemeManagerService>()
        setTheme(themeManager.getTheme())
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> finish()
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }
}
