package com.justwen.androidnga.ui

import android.app.Activity
import android.content.Context
import android.os.Build
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.FrameLayout
import androidx.annotation.ColorInt
import androidx.annotation.IdRes
import androidx.annotation.StyleRes
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.appbar.AppBarLayout

/**
 * Builds the programmatic classic toolbar template (`CoordinatorLayout` -> `AppBarLayout` +
 * `Toolbar` + `FrameLayout`) with `AppBarLayout.ScrollingViewBehavior` and resolved
 * `actionBarSize`.
 */
fun buildToolbarTemplateView(
    context: Context,
    @IdRes contentId: Int = R.id.main_content,
    @StyleRes appBarThemeOverlayRes: Int,
    @StyleRes toolbarPopupThemeRes: Int,
): View {
    val root = CoordinatorLayout(context).apply {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
    }
    val appBarContext = ContextThemeWrapper(context, appBarThemeOverlayRes)
    val actionBarSize = TypedValue().let { tv ->
        if (context.theme.resolveAttribute(androidx.appcompat.R.attr.actionBarSize, tv, true)) {
            TypedValue.complexToDimensionPixelSize(tv.data, context.resources.displayMetrics)
        } else {
            ViewGroup.LayoutParams.WRAP_CONTENT
        }
    }
    val toolbar = Toolbar(appBarContext).apply {
        id = R.id.toolbar
        popupTheme = toolbarPopupThemeRes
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
    val content = FrameLayout(context).apply {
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

/**
 * Configures the navigation bar color, disables API 29+ contrast scrim enforcement, optionally
 * paints the decor view background, and updates light navigation bar appearance.
 */
@Suppress("DEPRECATION")
fun configureNavigationBar(
    window: Window,
    @ColorInt backgroundColor: Int,
    lightNavigationBars: Boolean,
    applyDecorBackground: Boolean,
) {
    window.navigationBarColor = backgroundColor
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        window.isNavigationBarContrastEnforced = false
    }
    if (applyDecorBackground) {
        window.decorView.setBackgroundColor(backgroundColor)
    }
    val controller = WindowCompat.getInsetsController(window, window.decorView)
    controller.isAppearanceLightNavigationBars = lightNavigationBars
}

/**
 * Attaches an edge-to-edge window inset listener to `android.R.id.content` that inserts or
 * updates `R.id.status_bar` at parent index 0, preserves initial content padding while adding
 * bottom navigation bar insets, and optionally notifies [onNavigationBarInsetChanged].
 */
fun attachClassicEdgeToEdgeInsets(
    activity: Activity,
    statusBarColorProvider: (Context) -> Int,
    onNavigationBarInsetChanged: ((Int) -> Unit)? = null,
) {
    val contentView = activity.findViewById<View>(android.R.id.content) ?: return
    val initialPaddingLeft = contentView.paddingLeft
    val initialPaddingTop = contentView.paddingTop
    val initialPaddingRight = contentView.paddingRight
    val initialPaddingBottom = contentView.paddingBottom
    ViewCompat.setOnApplyWindowInsetsListener(contentView) { _, insets ->
        val statusBars = insets.getInsets(WindowInsetsCompat.Type.statusBars())
        val statusView = activity.window.decorView.findViewById<View?>(R.id.status_bar)
            ?: View(contentView.context).also { created ->
                created.id = R.id.status_bar
                val parent = contentView.parent as ViewGroup
                parent.addView(created, 0)
            }
        statusView.layoutParams = statusView.layoutParams?.apply {
            height = statusBars.top
        } ?: ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            statusBars.top,
        )
        statusView.setBackgroundColor(statusBarColorProvider(contentView.context))

        val navBars = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
        onNavigationBarInsetChanged?.invoke(navBars.bottom)
        contentView.setPadding(
            initialPaddingLeft,
            initialPaddingTop,
            initialPaddingRight,
            initialPaddingBottom + navBars.bottom,
        )
        insets
    }
}

/**
 * Binds [toolbar] as the classic `ActionBar` with home-as-up enabled when neither Miuix nor
 * Expressive chrome is active and no `supportActionBar` is currently set.
 */
fun AppCompatActivity.setupClassicToolbar(
    toolbar: Toolbar?,
    isModernChromeActive: Boolean,
) {
    if (isModernChromeActive) {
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
