package com.justwen.androidnga.ui.compose

import android.app.Activity
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.justwen.androidnga.base.router.ServiceRegistry
import com.justwen.androidnga.base.service.api.IThemeManagerService
import com.justwen.androidnga.ui.compose.classic.ClassicColors
import com.justwen.androidnga.ui.compose.classic.EdgeSwipeBackHelper
import com.justwen.androidnga.ui.compose.classic.classicColorsFor
import com.justwen.androidnga.ui.compose.expressive.expressiveColorsFor
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeOwner
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeState
import com.justwen.androidnga.ui.compose.miuix.MiuixTransitions
import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle
import com.justwen.androidnga.ui.compose.miuix.PredictiveBack
import com.justwen.androidnga.ui.compose.miuix.recreateIfAppearanceChanged

internal const val MIUIX_DARK_SURFACE_ARGB: Int = 0xFF000000.toInt()
internal const val MIUIX_LIGHT_SURFACE_ARGB: Int = 0xFFF7F7F7.toInt()

/**
 * Resolves the container/window background ARGB color for Compose-hosted activities across
 * Miuix, Material 3 Expressive, and Classic appearances.
 */
fun resolveComposeContainerBackgroundArgb(
    context: Context?,
    isMiuixStyle: Boolean,
    isExpressiveStyle: Boolean,
    themeManager: IThemeManagerService? = ServiceRegistry.getOrNull(),
    classicContainerColor: (ClassicColors) -> Color = { colors ->
        if (isExpressiveStyle) colors.windowBackground else colors.rowPrimary
    },
): Int {
    val isDark = themeManager?.isNightMode() == true
    if (isMiuixStyle) {
        return if (isDark) MIUIX_DARK_SURFACE_ARGB else MIUIX_LIGHT_SURFACE_ARGB
    }
    val colors = if (isExpressiveStyle) {
        expressiveColorsFor(
            context = context,
            darkTheme = isDark,
            presetKey = themeManager?.getExpressiveColorScheme(),
            dynamicColor = themeManager?.isExpressiveDynamicColor() == true,
        )
    } else {
        classicColorsFor(
            darkTheme = isDark,
            themeIndex = themeManager?.getThemeIndex() ?: 2,
        )
    }
    return classicContainerColor(colors).toArgb()
}

/**
 * Composition delegate owning per-Activity appearance state ([MiuixChromeOwner]), predictive back
 * registration, 3-button-nav edge swipe-back, Miuix activity transitions, and resume recreation.
 */
class ActivityAppearanceShell internal constructor(
    private val readIsMiuix: () -> Boolean,
    private val readIsExpressive: () -> Boolean,
    private val installPredictiveBack: (Activity) -> Unit,
    private val createEdgeSwipeBack: (
        activity: Activity,
        isMiuixStyle: Boolean,
        nativeSplitTransition: Boolean,
        swipeBackEnabled: Boolean,
        isRootActivity: Boolean,
    ) -> EdgeSwipeBackHelper?,
    private val applyMiuixTransitions: (
        activity: Activity,
        opaqueWindow: Boolean,
        legacyOpenHandled: Boolean,
    ) -> Unit,
) : MiuixChromeOwner {

    constructor() : this(
        readIsMiuix = NgaUiStyle::isMiuix,
        readIsExpressive = NgaUiStyle::isExpressive,
        installPredictiveBack = { PredictiveBack.install(it as ComponentActivity) },
        createEdgeSwipeBack = EdgeSwipeBackHelper::createIfEnabled,
        applyMiuixTransitions = MiuixTransitions::apply,
    )

    override val miuixChrome: MiuixChromeState = MiuixChromeState()

    override var isMiuixStyle: Boolean = false
        private set

    override var isExpressiveStyle: Boolean = false
        private set

    private var edgeSwipeBackHelper: EdgeSwipeBackHelper? = null

    val hasEdgeSwipeBack: Boolean
        get() = edgeSwipeBackHelper != null

    /** Captures the active appearance before `super.onCreate` and theme setup. */
    fun captureAppearance(
        isMiuix: Boolean = readIsMiuix(),
        isExpressive: Boolean = readIsExpressive(),
    ) {
        isMiuixStyle = isMiuix
        isExpressiveStyle = isExpressive
    }

    /** Installs predictive back, edge swipe-back, and Miuix transitions after `super.onCreate`. */
    fun onCreateAfterSuper(
        activity: ComponentActivity,
        nativeSplitTransition: Boolean = false,
        swipeBackEnabled: Boolean = true,
        isRootActivity: Boolean = false,
        legacyOpenHandled: Boolean = false,
    ) = attachAfterSuper(
        activity = activity,
        nativeSplitTransition = nativeSplitTransition,
        swipeBackEnabled = swipeBackEnabled,
        isRootActivity = isRootActivity,
        legacyOpenHandled = legacyOpenHandled,
    )

    internal fun attachAfterSuper(
        activity: Activity,
        nativeSplitTransition: Boolean = false,
        swipeBackEnabled: Boolean = true,
        isRootActivity: Boolean = false,
        legacyOpenHandled: Boolean = false,
    ) {
        installPredictiveBack(activity)
        edgeSwipeBackHelper = createEdgeSwipeBack(
            activity,
            isMiuixStyle,
            nativeSplitTransition,
            swipeBackEnabled,
            isRootActivity,
        )
        if (isMiuixStyle && !nativeSplitTransition && !isRootActivity) {
            applyMiuixTransitions(activity, !hasEdgeSwipeBack, legacyOpenHandled)
        }
    }

    fun onPostCreate(contentBackgroundColor: () -> Int) {
        edgeSwipeBackHelper?.onPostCreate(contentBackgroundColor())
    }

    /**
     * Recreates [activity] if the global appearance changed since creation. Otherwise refreshes
     * the swipe-back content background when [contentBackgroundColor] is provided.
     *
     * @return `true` when [Activity.recreate] was triggered.
     */
    fun <T> onResume(
        activity: T,
        contentBackgroundColor: (() -> Int)? = null,
    ): Boolean where T : Activity, T : MiuixChromeOwner {
        if (activity.recreateIfAppearanceChanged()) {
            return true
        }
        if (contentBackgroundColor != null) {
            edgeSwipeBackHelper?.let { it.setContentBackgroundColor(contentBackgroundColor()) }
        }
        return false
    }

    fun disableSwipeBack() {
        edgeSwipeBackHelper = null
    }
}
