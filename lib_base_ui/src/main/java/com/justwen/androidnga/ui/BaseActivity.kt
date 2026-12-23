package com.justwen.androidnga.ui

import android.content.res.Configuration
import android.os.Bundle
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.appbar.AppBarLayout
import com.justwen.androidnga.base.router.ServiceRegistry
import com.justwen.androidnga.base.service.api.IThemeManagerService
import com.justwen.androidnga.ui.compose.classic.EdgeSwipeBackHelper
import com.justwen.androidnga.ui.compose.expressive.expressiveViewShell
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeOwner
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeState
import com.justwen.androidnga.ui.compose.miuix.MiuixTransitions
import com.justwen.androidnga.ui.compose.miuix.PredictiveBack
import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle
import com.justwen.androidnga.ui.compose.miuix.miuixViewShell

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
        val backgroundColor = resolveWindowBackgroundColor()
        window.navigationBarColor = backgroundColor
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        if (edgeSwipeBackHelper == null) {
            window.decorView.setBackgroundColor(backgroundColor)
        }
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightNavigationBars =
            (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) !=
                android.content.res.Configuration.UI_MODE_NIGHT_YES
    }

    private fun initEdgeToEdge() {
        enableEdgeToEdge()
        val contentView = findViewById<View>(android.R.id.content)
        // Miuix and Expressive pages pad the system bars inside their own Compose shell.
        if (contentView != null && !isMiuixStyle && !isExpressiveStyle) {
            val initialPaddingLeft = contentView.paddingLeft
            val initialPaddingTop = contentView.paddingTop
            val initialPaddingRight = contentView.paddingRight
            val initialPaddingBottom = contentView.paddingBottom
            ViewCompat.setOnApplyWindowInsetsListener(
                contentView
            ) { _, insets ->
                val stateBars = insets.getInsets(WindowInsetsCompat.Type.statusBars())
                val statusView = window.decorView.findViewById<View?>(R.id.status_bar)
                    ?: View(contentView.context).also { created ->
                        created.id = R.id.status_bar
                        val parent = contentView.parent as ViewGroup
                        parent.addView(created, 0)
                    }
                statusView.layoutParams = statusView.layoutParams?.apply {
                    height = stateBars.top
                } ?: ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    stateBars.top
                )
                statusView.setBackgroundColor(getPrimaryColor())

                val navaBars = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
                mNaviBarHeight = navaBars.bottom
                contentView.setPadding(
                    initialPaddingLeft,
                    initialPaddingTop,
                    initialPaddingRight,
                    initialPaddingBottom + navaBars.bottom
                )
                insets
            }
        }
    }

    private fun getPrimaryColor(): Int {
        val typedValue = TypedValue()
        theme.resolveAttribute(androidx.appcompat.R.attr.colorPrimary, typedValue, true)
        return typedValue.data
    }

    protected fun createToolbarTemplateView(contentId: Int = R.id.main_content): View {
        val root = CoordinatorLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        val appBarContext = ContextThemeWrapper(
            this,
            androidx.appcompat.R.style.ThemeOverlay_AppCompat_Dark_ActionBar,
        )
        val actionBarSize = TypedValue().let { tv ->
            if (theme.resolveAttribute(androidx.appcompat.R.attr.actionBarSize, tv, true)) {
                TypedValue.complexToDimensionPixelSize(tv.data, resources.displayMetrics)
            } else {
                ViewGroup.LayoutParams.WRAP_CONTENT
            }
        }
        val isNight = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val toolbar = Toolbar(appBarContext).apply {
            id = R.id.toolbar
            popupTheme = if (isNight) {
                androidx.appcompat.R.style.ThemeOverlay_AppCompat_Dark
            } else {
                androidx.appcompat.R.style.ThemeOverlay_AppCompat_Light
            }
        }
        val appBar = AppBarLayout(appBarContext).apply {
            id = R.id.appbar
            addView(
                toolbar,
                AppBarLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    actionBarSize,
                ),
            )
        }
        val content = FrameLayout(this).apply {
            id = contentId
        }
        root.addView(
            appBar,
            CoordinatorLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        root.addView(
            content,
            CoordinatorLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ).apply {
                behavior = AppBarLayout.ScrollingViewBehavior()
            },
        )
        return root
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
        if (!isFinishing &&
            !NgaUiStyle.appearanceExitInProgress &&
            (isMiuixStyle != NgaUiStyle.isMiuix() || isExpressiveStyle != NgaUiStyle.isExpressive())
        ) {
            recreate()
        }
    }

    open fun setupToolbar(toolbar: Toolbar = findViewById(R.id.toolbar)) {
        if (isMiuixStyle || isExpressiveStyle) {
            return
        }
        if (supportActionBar == null) {
            setSupportActionBar(toolbar)
            supportActionBar?.apply {
                setDisplayHomeAsUpEnabled(true)
                setHomeButtonEnabled(true)
            }
        }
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
