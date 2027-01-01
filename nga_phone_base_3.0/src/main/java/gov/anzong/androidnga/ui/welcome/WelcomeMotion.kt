package gov.anzong.androidnga.ui.welcome

import android.view.animation.AnimationUtils
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import com.justwen.androidnga.ui.compose.expressive.ExpressiveMotion
import gov.anzong.androidnga.R
import sp.phone.common.Constants

/** Animate whole themed pages, including the toolbar and actions, with a single navigation owner. */
@Composable
internal fun WelcomePages(page: Int, style: String, content: @Composable (Int, Boolean) -> Unit) {
    val context = LocalContext.current
    val easing = remember(context) {
        val interpolator = AnimationUtils.loadInterpolator(context, R.interpolator.miuix_nav_easing)
        Easing(interpolator::getInterpolation)
    }
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    val pages = updateTransition(page, label = "welcome")
    val moving = pages.currentState != pages.targetState || pages.isRunning
    // Neither the outgoing controls nor the arriving primary button should advance a second step.
    val shield = if (!moving) Modifier else Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    }
    pages.AnimatedContent(
        modifier = Modifier.fillMaxSize().clipToBounds().then(shield),
        transitionSpec = {
            val returning = targetState < initialState
            welcomeTransform(style, returning, direction, easing)
                // AnimatedContent retains a page's entry Z. Equal negative Z on consecutive
                // pops would draw the covered page on top of the foreground.
                .apply { targetContentZIndex = targetState.toFloat() }
                .using(null)
        },
    ) { step ->
        // The moving foreground stays opaque in Miuix; only the covered page darkens.
        val depth = if (style == Constants.UI_STYLE_MIUIX && step == minOf(pages.currentState, pages.targetState)) {
            val dim = transition.animateFloat({ tween(500, easing = easing) }, label = "welcomeDim") {
                if (it == EnterExitState.Visible) 0f else .5f
            }
            Modifier.drawWithContent {
                drawContent()
                if (dim.value > 0f) drawRect(Color.Black, alpha = dim.value)
            }
        } else Modifier
        Box(Modifier.fillMaxSize().then(depth)) { content(step, !moving && page == step) }
    }
}

private fun AnimatedContentTransitionScope<Int>.welcomeTransform(
    style: String, back: Boolean, direction: Int, easing: Easing,
): ContentTransform {
    if (style == Constants.UI_STYLE_EXPRESSIVE) {
        // Keep a solid page underneath the short spring and fade in either direction.
        return if (back) {
            val exit = slideOutHorizontally(ExpressiveMotion.spatialSpring()) { direction * it / 5 } +
                scaleOut(ExpressiveMotion.spatialSpring(), targetScale = .94f) +
                fadeOut(ExpressiveMotion.effectsSpring())
            scaleIn(ExpressiveMotion.spatialSpring(), initialScale = 1.03f) togetherWith exit
        } else {
            val enter = slideInHorizontally(ExpressiveMotion.spatialSpring()) { direction * it / 5 } +
                scaleIn(ExpressiveMotion.spatialSpring(), initialScale = .94f) +
                fadeIn(ExpressiveMotion.effectsSpring())
            val under = scaleOut(ExpressiveMotion.spatialSpring(), targetScale = 1.03f)
            enter togetherWith (under + ExitTransition.KeepUntilTransitionsFinished)
        }
    }
    val miuix = style == Constants.UI_STYLE_MIUIX
    val motion = if (miuix) tween<IntOffset>(500, easing = easing) else tween(300)
    val divisor = if (miuix) 4 else 1
    return slideInHorizontally(motion) { direction * if (back) -it / divisor else it } togetherWith
        slideOutHorizontally(motion) { direction * if (back) it else -it / divisor }
}
