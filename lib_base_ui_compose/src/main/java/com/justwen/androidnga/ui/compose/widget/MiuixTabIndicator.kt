package com.justwen.androidnga.ui.compose.widget

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch

/** The actual tab's two animated bounds; layout may observe left without recomposing the row. */
internal class MiuixTabIndicator(
    val left: State<Int>,
    val width: State<Int>,
)

/**
 * Drives the existing Miuix indicator with explicit animation jobs.
 * Completion is emitted by the animation owner after both jobs return, not by a SideEffect that
 * depends on the tab-row composition being invalidated by layout-only offset state reads.
 */
@Composable
internal fun rememberMiuixTabIndicator(
    selectedTabIndex: Int,
    targetPair: Pair<Int, Int>?,
    animationToken: Any?,
    onAnimationFinished: ((Int, Any?) -> Unit)?,
): MiuixTabIndicator {
    val targetLeft = targetPair?.first ?: 0
    val targetWidth = targetPair?.second ?: 0
    val left = remember { Animatable(targetLeft, Int.VectorConverter) }
    val width = remember { Animatable(targetWidth, Int.VectorConverter) }
    val latestCallback by rememberUpdatedState(onAnimationFinished)

    LaunchedEffect(targetPair, selectedTabIndex, animationToken) {
        val bounds = targetPair ?: return@LaunchedEffect
        coroutineScope {
            val leftAnimation = launch {
                if (left.value != bounds.first) left.animateTo(bounds.first, tween(200, easing = LinearEasing))
            }
            val widthAnimation = launch {
                if (width.value != bounds.second) width.animateTo(bounds.second, tween(200, easing = LinearEasing))
            }
            joinAll(leftAnimation, widthAnimation)
        }
        // A superseded job may never borrow a newer selection's token.
        latestCallback?.invoke(selectedTabIndex, animationToken)
    }

    return remember(left, width) { MiuixTabIndicator(left.asState(), width.asState()) }
}