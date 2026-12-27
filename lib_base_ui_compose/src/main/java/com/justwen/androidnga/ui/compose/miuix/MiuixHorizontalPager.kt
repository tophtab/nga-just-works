package com.justwen.androidnga.ui.compose.miuix

import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerScope
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import gov.anzong.androidnga.common.PreferenceKey.KEY_MIUIX_PAGER_GESTURE
import top.yukonga.miuix.kmp.utils.PagerGestureNestedScrollConnection
import top.yukonga.miuix.kmp.utils.PagerInterceptionMode
import top.yukonga.miuix.kmp.utils.PagerNavigationSpringSpec
import top.yukonga.miuix.kmp.utils.pagerGestureOverride

/** Values persisted independently of the library enum's ordering. */
enum class MiuixPagerGesture(val value: String) {
    Default("default"),
    CrossAxis("cross_axis"),
}

internal val LocalMiuixPagerGesture = compositionLocalOf { MiuixPagerGesture.Default }
val miuixPagerGesture: MiuixPagerGesture @Composable get() = LocalMiuixPagerGesture.current

@Composable
internal fun rememberMiuixPagerGesture(): MiuixPagerGesture = rememberMiuixPreference(KEY_MIUIX_PAGER_GESTURE) { prefs ->
    when (prefs.getString(KEY_MIUIX_PAGER_GESTURE, null)) {
        MiuixPagerGesture.CrossAxis.value -> MiuixPagerGesture.CrossAxis
        else -> MiuixPagerGesture.Default
    }
}

/** Keeps native behavior outside Miuix or when set to Default, and respects every caller's swipe lock. */
@Composable
fun MiuixHorizontalPager(
    state: PagerState,
    modifier: Modifier = Modifier,
    userScrollEnabled: Boolean = true,
    beyondViewportPageCount: Int = PagerDefaults.BeyondViewportPageCount,
    key: ((index: Int) -> Any)? = null,
    overscrollEffect: OverscrollEffect? = rememberOverscrollEffect(),
    onCrossAxisSwipeStarted: (() -> Unit)? = null,
    content: @Composable PagerScope.(page: Int) -> Unit,
) {
    val crossAxis = miuixPagerGesture == MiuixPagerGesture.CrossAxis && userScrollEnabled
    val fling = if (crossAxis) PagerDefaults.flingBehavior(state, snapAnimationSpec = PagerNavigationSpringSpec)
    else PagerDefaults.flingBehavior(state)
    HorizontalPager(
        state = state,
        modifier = if (crossAxis) {
            modifier.pagerGestureOverride(
                pagerState = state,
                flingBehavior = fling,
                mode = PagerInterceptionMode.CrossAxis,
                onTriggered = onCrossAxisSwipeStarted,
            )
        } else modifier,
        userScrollEnabled = userScrollEnabled && !crossAxis,
        flingBehavior = fling,
        pageNestedScrollConnection = if (crossAxis) PagerGestureNestedScrollConnection
        else PagerDefaults.pageNestedScrollConnection(state, Orientation.Horizontal),
        beyondViewportPageCount = beyondViewportPageCount,
        key = key,
        overscrollEffect = overscrollEffect,
        pageContent = content,
    )
}
