package gov.anzong.androidnga.activity

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.appbar.AppBarLayout
import com.justwen.androidnga.ui.attachClassicEdgeToEdgeInsets
import com.justwen.androidnga.ui.buildToolbarTemplateView
import com.justwen.androidnga.ui.configureNavigationBar
import com.justwen.androidnga.ui.setupClassicToolbar
import gov.anzong.androidnga.NgaClientApp
import gov.anzong.androidnga.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class WindowChromeHelpersTest {

    // Check before resuming a host: even a single frame can enqueue a real install report.
    @Before
    fun keepProductionServicesOutOfWindowTests() {
        assertFalse(RuntimeEnvironment.getApplication() is NgaClientApp)
    }

    class NoActionBarHostActivity : AppCompatActivity() {
        override fun onCreate(savedInstanceState: Bundle?) {
            setTheme(R.style.AppThemeDayNightBrown_NoActionBar)
            super.onCreate(savedInstanceState)
        }
    }

    @Test
    fun buildToolbarTemplateView_buildsHierarchyAndAppliesOverlays() {
        Robolectric.buildActivity(NoActionBarHostActivity::class.java).setup().use { controller ->
            val activity = controller.get()

            val root = buildToolbarTemplateView(
                context = activity,
                contentId = R.id.container,
                appBarThemeOverlayRes = R.style.AppTheme_AppBarOverlay,
                toolbarPopupThemeRes = R.style.AppTheme_PopupOverlay,
            )

            assertTrue(root is CoordinatorLayout)
            val appBar = root.findViewById<AppBarLayout>(R.id.appbar)
            val toolbar = root.findViewById<Toolbar>(R.id.toolbar)
            val content = root.findViewById<FrameLayout>(R.id.container)
            assertNotNull(appBar)
            assertNotNull(toolbar)
            assertNotNull(content)
            assertEquals(R.style.AppTheme_PopupOverlay, toolbar.popupTheme)
            val contentLp = content.layoutParams as CoordinatorLayout.LayoutParams
            assertTrue(contentLp.behavior is AppBarLayout.ScrollingViewBehavior)
        }
    }

    @Test
    fun configureNavigationBar_setsContrastLightAppearanceAndOptionalDecorBackground() {
        Robolectric.buildActivity(NoActionBarHostActivity::class.java).setup().use { controller ->
            val window = controller.get().window
            window.decorView.background = ColorDrawable(Color.DKGRAY)

            configureNavigationBar(
                window = window,
                backgroundColor = Color.BLUE,
                lightNavigationBars = true,
                applyDecorBackground = false,
            )
            assertFalse(window.isNavigationBarContrastEnforced)
            assertEquals(Color.DKGRAY, (window.decorView.background as ColorDrawable).color)
            assertTrue(WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightNavigationBars)

            configureNavigationBar(
                window = window,
                backgroundColor = Color.GREEN,
                lightNavigationBars = false,
                applyDecorBackground = true,
            )
            assertEquals(Color.GREEN, (window.decorView.background as ColorDrawable).color)
            assertFalse(WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightNavigationBars)
        }
    }

    @Test
    fun attachClassicEdgeToEdgeInsets_insertsStatusBarAndPadsBottomNav() {
        Robolectric.buildActivity(NoActionBarHostActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val contentView = activity.findViewById<View>(android.R.id.content)
            contentView.setPadding(4, 8, 12, 16)

            var reportedNavBottom = -1
            attachClassicEdgeToEdgeInsets(
                activity = activity,
                statusBarColorProvider = { Color.RED },
                onNavigationBarInsetChanged = { reportedNavBottom = it },
            )

            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, 48, 0, 0))
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 32))
                .build()
            ViewCompat.dispatchApplyWindowInsets(contentView, insets)

            val parent = contentView.parent as ViewGroup
            val statusView = parent.getChildAt(0)
            assertEquals(R.id.status_bar, statusView.id)
            assertEquals(48, statusView.layoutParams.height)
            assertEquals(Color.RED, (statusView.background as ColorDrawable).color)
            assertEquals(32, reportedNavBottom)
            assertEquals(4, contentView.paddingLeft)
            assertEquals(8, contentView.paddingTop)
            assertEquals(12, contentView.paddingRight)
            assertEquals(16 + 32, contentView.paddingBottom)
        }
    }

    @Test
    fun setupClassicToolbar_skipsModernChromeAndBindsClassicToolbar() {
        Robolectric.buildActivity(NoActionBarHostActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val toolbar = Toolbar(activity)

            activity.setupClassicToolbar(toolbar, isModernChromeActive = true)
            assertNull(activity.supportActionBar)

            activity.setupClassicToolbar(toolbar, isModernChromeActive = false)
            assertNotNull(activity.supportActionBar)
        }
    }
}
