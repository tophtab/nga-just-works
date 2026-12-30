package gov.anzong.androidnga.activity

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.view.OneShotPreDrawListener
import androidx.lifecycle.Lifecycle
import com.justwen.androidnga.cloud.CloudServerManager
import com.justwen.androidnga.ui.attachClassicEdgeToEdgeInsets
import com.justwen.androidnga.ui.buildToolbarTemplateView
import com.justwen.androidnga.ui.compose.classic.EdgeSwipeBackHelper
import com.justwen.androidnga.ui.compose.expressive.expressiveViewShell
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeOwner
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeState
import com.justwen.androidnga.ui.compose.miuix.MiuixTransitions
import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle
import com.justwen.androidnga.ui.compose.miuix.PredictiveBack
import com.justwen.androidnga.ui.compose.miuix.miuixViewShell
import com.justwen.androidnga.ui.compose.miuix.recreateIfAppearanceChanged
import com.justwen.androidnga.ui.configureNavigationBar
import com.justwen.androidnga.ui.setupClassicToolbar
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

    /** Title and options-menu state published to Miuix pages; unused by the classic UI. */
    final override val miuixChrome: MiuixChromeState = MiuixChromeState()

    /** Whether this Activity was created with the Miuix appearance. */
    final override var isMiuixStyle: Boolean = false
        private set

    /** Whether this Activity was created with the Material 3 Expressive appearance. */
    final override var isExpressiveStyle: Boolean = false
        private set

    private var mNativeSplitTransition: Boolean = false
    private var mNotificationResumeGeneration: Int = 0
    private var mSwipeBackEnabled: Boolean = true
    private var mEdgeSwipeBackHelper: EdgeSwipeBackHelper? = null

    protected open fun setSwipeBackEnable(enable: Boolean) {
        mSwipeBackEnabled = enable
        if (!enable) {
            mEdgeSwipeBackHelper = null
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        mConfig = PhoneConfiguration.getInstance()
        isMiuixStyle = ThemeManager.getInstance().isMiuixStyle()
        isExpressiveStyle = ThemeManager.getInstance().isExpressiveStyle()
        updateThemeUi()
        if (this is MainActivity) {
            theme.applyStyle(R.style.NgaOpaqueRootWindow, true)
        }
        val tabletSplit = TabletSplit.ownsPageTransition(this)
        mNativeSplitTransition = isMiuixStyle && tabletSplit
        if (mNativeSplitTransition) {
            // Be opaque before window creation, rather than converting an already
            // launched translucent surface while the system starts its first split.
            theme.applyStyle(R.style.NgaNativeSplitWindow, true)
        }
        super.onCreate(savedInstanceState)
        // First back callback, so page-specific callbacks added later still run before it.
        PredictiveBack.install(this)

        mEdgeSwipeBackHelper = EdgeSwipeBackHelper.createIfEnabled(
            activity = this,
            isMiuixStyle = isMiuixStyle,
            nativeSplitTransition = mNativeSplitTransition,
            swipeBackEnabled = mSwipeBackEnabled,
            isRootActivity = this is MainActivity,
        )

        if (mNativeSplitTransition && Build.VERSION.SDK_INT >= 30) {
            // A client theme alone does not update system_server's ActivityRecord.
            // Synchronize opacity, but leave all motion to native embedding alone.
            setTranslucent(false)
        }
        if (isMiuixStyle && !mNativeSplitTransition && this !is MainActivity) {
            MiuixTransitions.apply(
                this, opaqueWindow = mEdgeSwipeBackHelper == null,
                legacyOpenHandled = this is SettingsActivity && intent.getBooleanExtra(SettingsActivity.EXTRA_HOME_SLIDE, false),
            )
        }

        try {
            configureSystemBars()
        } catch (e: Exception) {
            NLog.e("configure system bars exception occur: $e")
        }
        enableEdge2Edge()
    }

    override fun onPostCreate(savedInstanceState: Bundle?) {
        super.onPostCreate(savedInstanceState)
        mEdgeSwipeBackHelper?.onPostCreate(ContextUtils.getColor(pageBackgroundColor()))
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

    /**
     * Android 15 enforces edge-to-edge for targetSdk 35. Configure both the
     * legacy window color and the decor background so transparent gesture/IME
     * navigation areas still use the active NGA theme instead of white.
     */
    private fun configureSystemBars() {
        configureNavigationBar(
            window = window,
            backgroundColor = ContextUtils.getColor(pageBackgroundColor()),
            lightNavigationBars = !ThemeManager.getInstance().isNightMode(),
            applyDecorBackground = mEdgeSwipeBackHelper == null,
        )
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
    protected open fun createToolbarTemplateView(contentId: Int = R.id.main_content): View =
        buildToolbarTemplateView(
            context = this,
            contentId = contentId,
            appBarThemeOverlayRes = R.style.AppTheme_AppBarOverlay,
            toolbarPopupThemeRes = R.style.AppTheme_PopupOverlay,
        )

    /**
     * Sets a programmatic toolbar template as content, wrapping [contentId] inside Miuix chrome
     * when [isMiuixPage] is true.
     */
    protected open fun setClassicOrMiuixContentView(contentId: Int) {
        val classic = createToolbarTemplateView(contentId)
        val content = classic.findViewById<View>(contentId) ?: classic
        when {
            isMiuixPage() -> setContentView(miuixViewShell(this, classic, content))
            isExpressiveStyle -> setContentView(expressiveViewShell(this, classic, content))
            else -> setContentView(classic)
        }
    }

    /**
     * The window background. In the Miuix / Expressive appearances every page takes the active
     * appearance surface so tablet split transitions and drag veils stay seamless.
     */
    private fun pageBackgroundColor(): Int = when {
        isMiuixPage() || isMiuixStyle -> R.color.miuix_surface
        isExpressiveStyle -> R.color.expressive_surface
        else -> R.color.background_color
    }

    fun setComposeEnabled(composeEnabled: Boolean) {
        mComposeEnabled = composeEnabled
    }

    private fun enableEdge2Edge() {
        if (mToolbarEnabled && !mComposeEnabled && !isMiuixPage() && !isExpressiveStyle) {
            attachClassicEdgeToEdgeInsets(
                activity = this,
                statusBarColorProvider = { context ->
                    ThemeManager.getInstance().getPrimaryColor(context)
                },
            )
        }
    }

    protected open fun setToolbarEnabled(enabled: Boolean) {
        mToolbarEnabled = enabled
    }

    open fun setupToolbar(toolbar: Toolbar?) {
        // Miuix / Expressive pages draw their own Compose top app bar from MiuixChromeState;
        // the classic toolbar is only kept (hidden) for view bindings.
        setupClassicToolbar(toolbar, isModernChromeActive = isMiuixPage() || isExpressiveStyle)
    }

    open fun setupToolbar() {
        setupToolbar(findViewById(R.id.toolbar))
    }

    protected open fun updateThemeUi() {
        val tm = ThemeManager.getInstance()
        setTheme(tm.getTheme(mToolbarEnabled))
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
        view?.fitsSystemWindows = !mToolbarEnabled && !isMiuixPage() && !isExpressiveStyle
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
        if (!recreateIfAppearanceChanged() &&
            !isFinishing &&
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
