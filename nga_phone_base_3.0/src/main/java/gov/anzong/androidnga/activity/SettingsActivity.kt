package gov.anzong.androidnga.activity

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.view.ViewAnimationUtils
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.justwen.androidnga.ui.compose.theme.AppM3Theme
import com.justwen.androidnga.ui.compose.widget.M3TopAppBarEx
import com.justwen.androidnga.ui.compose.widget.TopAppBarData
import com.justwen.androidnga.ui.compose.widget.TopAppBarNavigationIcon
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.ThemeUtils
import sp.phone.ui.fragment.SettingsFragment
import kotlin.math.hypot

class SettingsActivity : BaseActivity() {

    private var classicTitle by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        setToolbarEnabled(true)
        setComposeEnabled(true)
        super.onCreate(savedInstanceState)
        if (classicTitle.isEmpty()) {
            classicTitle = title?.toString().orEmpty()
        }
        if (isMiuixPage()) {
            setMiuixContentView(R.id.container)
        } else {
            setContentView(createClassicContentView())
        }
        setupFragment()
        if (sRecreated) {
            window.setWindowAnimations(android.R.style.Animation_Toast)
            sRecreated = false
            ThemeUtils.init(this)
            setResult(Activity.RESULT_OK)
            val contentView = findViewById<View>(android.R.id.content)
            contentView?.post { startAnimation(contentView) }
        }
    }

    private fun createClassicContentView(): View {
        val topBar = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AppM3Theme {
                    val colorScheme = MaterialTheme.colorScheme
                    val darkIconsForNav = colorScheme.background.luminance() > 0.5f
                    SideEffect {
                        @Suppress("DEPRECATION")
                        window.statusBarColor = colorScheme.primary.toArgb()
                        @Suppress("DEPRECATION")
                        window.navigationBarColor = colorScheme.background.toArgb()
                        WindowCompat.getInsetsController(window, window.decorView).apply {
                            isAppearanceLightStatusBars = false
                            isAppearanceLightNavigationBars = darkIconsForNav
                        }
                    }
                    val topAppBarData = TopAppBarData(title = classicTitle).apply {
                        navigationIcon = TopAppBarNavigationIcon.Back
                        showNavigationIcon = true
                        navigationIconAction = { onBackPressedDispatcher.onBackPressed() }
                    }
                    M3TopAppBarEx(topAppBarData = topAppBarData)
                }
            }
        }
        val container = FrameLayout(this).apply {
            id = R.id.container
        }
        ViewCompat.setOnApplyWindowInsetsListener(container) { view, insets ->
            val navBars = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            view.setPadding(
                view.paddingLeft,
                view.paddingTop,
                view.paddingRight,
                navBars.bottom,
            )
            insets
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            addView(
                topBar,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
            addView(
                container,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    0,
                    1f,
                ),
            )
        }
    }

    private fun setupFragment() {
        val fm = supportFragmentManager
        val tag = SettingsFragment::class.java.simpleName
        if (fm.findFragmentByTag(tag) == null) {
            fm.beginTransaction()
                .replace(R.id.container, SettingsFragment(), tag)
                .commit()
        }
    }

    override fun setTitle(title: CharSequence?) {
        super.setTitle(title)
        classicTitle = title?.toString().orEmpty()
    }

    override fun setTitle(titleId: Int) {
        super.setTitle(titleId)
        classicTitle = getText(titleId).toString()
    }

    override fun isMiuixPage(): Boolean = isMiuixStyle

    private fun startAnimation(contentView: View) {
        val cx = contentView.width / 2
        val cy = contentView.height / 2
        val finalRadius = hypot(cx.toDouble(), cy.toDouble()).toFloat()
        ViewAnimationUtils.createCircularReveal(contentView, cx, cy, 0f, finalRadius).start()
    }

    override fun onDestroy() {
        sRecreated = false
        super.onDestroy()
    }

    companion object {
        @JvmField
        var sRecreated: Boolean = false
    }
}
