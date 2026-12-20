package gov.anzong.androidnga.activity

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.KeyEvent
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.view.OneShotPreDrawListener
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import com.google.android.material.appbar.AppBarLayout
import com.justwen.androidnga.cloud.CloudServerManager
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeOwner
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeState
import com.justwen.androidnga.ui.compose.miuix.MiuixTransitions
import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle
import com.justwen.androidnga.ui.compose.miuix.PredictiveBack
import com.justwen.androidnga.ui.compose.miuix.miuixViewShell
import gov.anzong.androidnga.R
import gov.anzong.androidnga.StartupTiming
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.common.util.NLog
import gov.anzong.androidnga.ui.TabletSplit
import sp.phone.common.NotificationController
import sp.phone.common.PhoneConfiguration
import sp.phone.theme.ThemeManager
import java.util.function.BooleanSupplier

/**
 * Created by liuboyu on 16/6/28.
 */
abstract class BaseActivity : AppCompatActivity(), MiuixChromeOwner {

    protected lateinit var mConfig: PhoneConfiguration

    private var mToolbarEnabled: Boolean = false

    private var mComposeEnabled: Boolean = false

    private var mNaviBarHeight: Int = 0

    /** Title and options-menu state published to Miuix pages; unused by the classic UI. */
    final override val miuixChrome: MiuixChromeState = MiuixChromeState()

    /** Whether this Activity was created with the Miuix appearance. */
    final override var isMiuixStyle: Boolean = false
        private set

    private var mNativeSplitTransition: Boolean = false
    private var mNotificationResumeGeneration: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        mConfig = PhoneConfiguration.getInstance()
        isMiuixStyle = ThemeManager.getInstance().isMiuixStyle()
        updateThemeUi()
        if (this is MainActivity) {
            theme.applyStyle(R.style.NgaOpaqueRootWindow, true)
        }
        mNativeSplitTransition = isMiuixStyle && TabletSplit.ownsPageTransition(this)
        if (mNativeSplitTransition) {
            // Be opaque before window creation, rather than converting an already
            // launched translucent surface while the system starts its first split.
            theme.applyStyle(R.style.NgaNativeSplitWindow, true)
        }
        super.onCreate(savedInstanceState)
        // First back callback, so page-specific callbacks added later still run before it.
        PredictiveBack.install(this)
        ThemeManager.getInstance().initializeWebTheme(this)

        if (mNativeSplitTransition && Build.VERSION.SDK_INT >= 30) {
            // A client theme alone does not update system_server's ActivityRecord.
            // Synchronize opacity, but leave all motion to native embedding alone.
            setTranslucent(false)
        }
        if (isMiuixStyle && !mNativeSplitTransition && this !is MainActivity) {
            MiuixTransitions.apply(this, true)
        }

        try {
            configureSystemBars()
        } catch (e: Exception) {
            NLog.e("configure system bars exception occur: $e")
        }
        enableEdge2Edge()
    }

    /** Only the reader toolbar uses this; system/gesture back keeps its existing owner. */
    fun navigateBackFromReaderToolbar() {
        if (isFinishing || isDestroyed) return
        ReaderToolbarBackAction.dispatch(
            mNativeSplitTransition,
            Build.VERSION.SDK_INT,
            Runnable { onBackPressedDispatcher.onBackPressed() },
            BooleanSupplier { isFinishing },
            Runnable {
                if (isMiuixStyle) {
                    MiuixTransitions.applyClose(this)
                }
            },
        )
    }

    protected open fun setSwipeBackEnable(enable: Boolean) = Unit

    protected open fun setSwipeBackEnabled(enabled: Boolean) = Unit

    /**
     * Android 15 enforces edge-to-edge for targetSdk 35. Configure both the
     * legacy window color and the decor background so transparent gesture/IME
     * navigation areas still use the active NGA theme instead of white.
     */
    @Suppress("DEPRECATION")
    private fun configureSystemBars() {
        val backgroundColor = ContextUtils.getColor(pageBackgroundColor())
        window.navigationBarColor = backgroundColor
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        window.decorView.setBackgroundColor(backgroundColor)

        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightNavigationBars = !ThemeManager.getInstance().isNightMode()
    }

    /**
     * Hosts a Miuix page in a plain container that keeps [containerId], the id of the classic
     * layout's fragment container: after an appearance change the FragmentManager restores the
     * existing fragments into their saved container id.
     */
    protected open fun setMiuixContentView(containerId: Int) {
        val container = FrameLayout(this).apply {
            id = containerId
            setBackgroundColor(ContextUtils.getColor(R.color.miuix_surface))
        }
        setContentView(container)
    }

    /**
     * Builds the programmatic classic toolbar template (AppBarLayout + Toolbar + FrameLayout)
     * without inflating any layout XML.
     */
    protected open fun createToolbarTemplateView(contentId: Int = R.id.main_content): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        val appBarContext = ContextThemeWrapper(this, R.style.AppTheme_AppBarOverlay)
        val actionBarSize = TypedValue().let { tv ->
            if (theme.resolveAttribute(androidx.appcompat.R.attr.actionBarSize, tv, true)) {
                TypedValue.complexToDimensionPixelSize(tv.data, resources.displayMetrics)
            } else {
                ViewGroup.LayoutParams.WRAP_CONTENT
            }
        }
        val toolbar = Toolbar(appBarContext).apply {
            id = R.id.toolbar
            popupTheme = R.style.AppTheme_PopupOverlay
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
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        root.addView(
            content,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f,
            ),
        )
        return root
    }

    /**
     * Sets a programmatic toolbar template as content, wrapping [contentId] inside Miuix chrome
     * when [isMiuixPage] is true.
     */
    protected open fun setClassicOrMiuixContentView(contentId: Int) {
        val classic = createToolbarTemplateView(contentId)
        if (!isMiuixPage()) {
            setContentView(classic)
            return
        }
        val content = classic.findViewById<View>(contentId)
        setContentView(miuixViewShell(this, classic, content ?: classic))
    }

    /**
     * Sets [layoutId] as the content. On Miuix pages the layout's toolbar area is replaced by a
     * Miuix top app bar and the view with [contentId] becomes the page body; every view of the
     * layout stays inflated so findViewById and view bindings work unchanged.
     */
    protected open fun setClassicOrMiuixContentView(layoutId: Int, contentId: Int) {
        val classic = layoutInflater.inflate(layoutId, null)
        if (!isMiuixPage()) {
            setContentView(classic)
            return
        }
        val content = classic.findViewById<View>(contentId)
        setContentView(miuixViewShell(this, classic, content ?: classic))
    }

    /**
     * The window background. In the Miuix appearance every page, including those whose content
     * is not a Miuix page (the Compose home screen), takes the Miuix surface: the system paints
     * the tablet split's drag veils and transitions with each pane's window background, which
     * was the classic beige on the home pane.
     */
    private fun pageBackgroundColor(): Int =
        if (isMiuixPage() || isMiuixStyle) R.color.miuix_surface else R.color.background_color

    fun setComposeEnabled(composeEnabled: Boolean) {
        mComposeEnabled = composeEnabled
    }

    private fun enableEdge2Edge() {
        val contentView = findViewById<View>(android.R.id.content)
        if (mToolbarEnabled && !mComposeEnabled && !isMiuixPage() && contentView != null) {
            val initialPaddingLeft = contentView.paddingLeft
            val initialPaddingTop = contentView.paddingTop
            val initialPaddingRight = contentView.paddingRight
            val initialPaddingBottom = contentView.paddingBottom
            ViewCompat.setOnApplyWindowInsetsListener(contentView) { _, insets ->
                val stateBars = insets.getInsets(WindowInsetsCompat.Type.statusBars())
                var statusView = window.decorView.findViewById<View?>(R.id.status_bar)
                if (statusView == null) {
                    val parent = contentView.parent as ViewGroup
                    statusView = View(contentView.context).apply {
                        id = R.id.status_bar
                    }
                    parent.addView(statusView, 0)
                }
                val statusLayoutParams = statusView.layoutParams?.apply {
                    height = stateBars.top
                } ?: ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    stateBars.top,
                )
                statusView.layoutParams = statusLayoutParams
                statusView.setBackgroundColor(
                    ThemeManager.getInstance().getPrimaryColor(contentView.context),
                )

                val navaBars = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
                mNaviBarHeight = navaBars.bottom
                contentView.setPadding(
                    initialPaddingLeft,
                    initialPaddingTop,
                    initialPaddingRight,
                    initialPaddingBottom + navaBars.bottom,
                )
                insets
            }
        }
    }

    // Android15上开启EdgeToEdge后adjustResize会失效，这里临时做下兼容
    protected open fun compatActivityAdjustResize(activity: Activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            return
        }
        val content = (activity.findViewById<ViewGroup>(android.R.id.content)).getChildAt(0)
        val r = Rect()
        content.viewTreeObserver.addOnGlobalLayoutListener {
            content.getWindowVisibleDisplayFrame(r)
            val screenHeight = content.rootView.height
            val keyboardHeight = screenHeight - r.bottom - mNaviBarHeight
            if (keyboardHeight > screenHeight / 4) { // 键盘高度超过屏幕1/4
                content.setPadding(0, 0, 0, keyboardHeight)
            } else {
                content.setPadding(0, 0, 0, 0)
            }
        }
    }

    protected open fun setToolbarEnabled(enabled: Boolean) {
        mToolbarEnabled = enabled
    }

    open fun setupToolbar(toolbar: Toolbar?) {
        // Miuix pages draw their own top app bar from MiuixChromeState; the classic toolbar is
        // only kept (hidden) for view bindings and must not become the ActionBar.
        if (isMiuixPage()) {
            return
        }
        if (toolbar != null && supportActionBar == null) {
            setSupportActionBar(toolbar)
            supportActionBar?.apply {
                setDisplayHomeAsUpEnabled(true)
                setHomeButtonEnabled(true)
            }
        }
    }

    open fun setupToolbar() {
        setupToolbar(findViewById(R.id.toolbar))
    }

    open fun setupActionBar() {
        if (mToolbarEnabled) {
            setupToolbar()
        } else {
            supportActionBar?.apply {
                setDisplayHomeAsUpEnabled(true)
                setHomeButtonEnabled(true)
            }
        }
    }

    protected open fun updateThemeUi() {
        val tm = ThemeManager.getInstance()
        setTheme(tm.getTheme(mToolbarEnabled))
    }

    @Deprecated("Use setupToolbar")
    open fun setupActionBar(toolbar: Toolbar?) {
        if (toolbar != null && supportActionBar == null) {
            setSupportActionBar(toolbar)
            supportActionBar?.apply {
                setDisplayHomeAsUpEnabled(true)
                setHomeButtonEnabled(true)
            }
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            android.R.id.home -> {
                finish()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        return try {
            super.dispatchTouchEvent(ev)
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        return try {
            super.dispatchKeyEvent(event)
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    override fun setContentView(view: View?) {
        super.setContentView(view)
        view?.fitsSystemWindows = !mToolbarEnabled && !isMiuixPage()
    }

    /**
     * Whether the visible page is drawn by Miuix components, which then own the system-bar
     * insets and colors. Hosts return true only for pages that have a Miuix implementation, so
     * the remaining legacy layouts keep the classic inset handling.
     */
    protected open fun isMiuixPage(): Boolean = false

    override fun onTitleChanged(title: CharSequence?, color: Int) {
        super.onTitleChanged(title, color)
        miuixChrome.updateTitle(title)
    }

    override fun invalidateOptionsMenu() {
        super.invalidateOptionsMenu()
        miuixChrome.invalidateMenu()
    }

    override fun onResume() {
        checkUpgrade()
        super.onResume()
        val resumeGeneration = ++mNotificationResumeGeneration
        val decor = window.decorView
        OneShotPreDrawListener.add(decor) {
            decor.post {
                // Optional badge/network work starts after a submitted frame, never ahead
                // of the cold-start traversal. A stale or finishing page cannot dispatch it.
                if (resumeGeneration == mNotificationResumeGeneration &&
                    !isFinishing &&
                    !isDestroyed &&
                    lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                ) {
                    StartupTiming.stage(
                        "notifications-after-draw",
                        Runnable { NotificationController.getInstance().checkNotificationDelay() },
                    )
                }
            }
        }
        // 外观在别的页面被切换时，返回栈里的页面回到前台再按新外观重建。
        if (!isFinishing &&
            !NgaUiStyle.appearanceExitInProgress &&
            isMiuixStyle != ThemeManager.getInstance().isMiuixStyle()
        ) {
            recreate()
        } else if (!isFinishing &&
            !NgaUiStyle.appearanceExitInProgress &&
            isMiuixStyle &&
            TabletSplit.ownsPageTransition(this) != mNativeSplitTransition
        ) {
            recreate()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val nextOwner = isMiuixStyle && TabletSplit.ownsPageTransition(this)
        if (nextOwner != mNativeSplitTransition &&
            !isFinishing &&
            !NgaUiStyle.appearanceExitInProgress
        ) {
            // Symmetrically release/restore helper listeners and Activity overrides.
            recreate()
        }
    }

    private fun checkUpgrade() {
        if (PreferenceUtils.getData(PreferenceKey.KEY_CHECK_UPGRADE_STATE, true)) {
            val time = PreferenceUtils.getData(PreferenceKey.KEY_CHECK_UPGRADE_TIME, 0L)
            if (System.currentTimeMillis() - time > 1000L * 60 * 60 * 24) {
                CloudServerManager.checkUpgrade()
                PreferenceUtils.putData(PreferenceKey.KEY_CHECK_UPGRADE_TIME, System.currentTimeMillis())
            }
        }
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        try {
            TabletSplit.preparePageTransition(this, intent)
            super.startActivityForResult(intent, requestCode, options)
        } catch (e: ActivityNotFoundException) {
            e.printStackTrace()
        }
    }
}
