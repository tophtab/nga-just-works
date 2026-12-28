package gov.anzong.androidnga.activity

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.view.ViewAnimationUtils
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.justwen.androidnga.ui.compose.classic.ClassicSystemBarsEffect
import com.justwen.androidnga.ui.compose.classic.ClassicTheme
import com.justwen.androidnga.ui.compose.classic.ClassicTopAppBar
import com.justwen.androidnga.ui.compose.classic.ClassicTopAppBarTitle
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.classic.classicColorsFor
import com.justwen.androidnga.ui.compose.expressive.expressiveColorsFor
import com.justwen.androidnga.ui.compose.miuix.MiuixTransitions
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.ThemeUtils
import sp.phone.theme.ThemeManager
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
        val tm = ThemeManager.getInstance()
        val palette = if (isExpressiveStyle) {
            expressiveColorsFor(this, tm.isNightMode(), tm.getExpressiveColorScheme(), tm.isExpressiveDynamicColor())
        } else {
            classicColorsFor(tm.isNightMode(), tm.getThemeIndex())
        }
        val topBar = ComposeView(this).apply {
            setBackgroundColor(palette.toolbarBackground.toArgb())
            elevation = if (isExpressiveStyle) 0f else 4f * resources.displayMetrics.density
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                ClassicTheme {
                    val colors = LocalClassicColors.current
                    ClassicSystemBarsEffect(
                        statusBarColor = colors.primaryDark,
                        navigationBarColor = colors.windowBackground,
                    )
                    ClassicTopAppBar(
                        title = { ClassicTopAppBarTitle(classicTitle) },
                        elevation = 0.dp,
                        navigationIcon = {
                            IconButton(onClick = { onBackPressedDispatcher.onBackPressed() }) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = null,
                                    tint = colors.toolbarText,
                                )
                            }
                        },
                    )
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
            clipChildren = false
            clipToPadding = false
            setBackgroundColor(palette.windowBackground.toArgb())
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

    override fun finish() {
        super.finish()
        // API 34+ keeps BaseActivity's persistent CLOSE override. Older Android
        // needs the one-shot close only after the Fragment declines local back.
        if (isMiuixStyle) MiuixTransitions.applyClose(this)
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
        internal const val EXTRA_HOME_SLIDE = "settings.homeSlide"
        var sRecreated: Boolean = false
    }
}
