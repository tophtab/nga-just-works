package gov.anzong.androidnga.activity.compose.drawer

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/** Remembered inside the current account key. Only the incoming views exist. */
internal class ProfileMotion(val account: Modifier, val details: Modifier)

@Composable
internal fun rememberProfileMotion(visible: Boolean, ready: Boolean): ProfileMotion {
    val account = remember { Animatable(if (visible) 0f else 1f) }
    val details = remember { Animatable(if (visible && ready) 0f else 1f) }
    var accountShown by remember { mutableStateOf(false) }
    // This instance lives inside key(state.ownerKey); re-entering the same cached owner
    // keeps its scroll and completed motion, while a new key gets fresh state.
    val reveal = remember { MiuixProfileRevealState() }
    LaunchedEffect(visible) {
        if (!visible) {
            account.snapTo(1f)
            return@LaunchedEffect
        }
        if (!accountShown) {
            account.snapTo(0f)
            account.animateTo(1f, tween(230, easing = LinearOutSlowInEasing))
            accountShown = true
        }
    }
    LaunchedEffect(visible, ready) {
        if (!ready) {
            reveal.clear()
            details.snapTo(1f)
            return@LaunchedEffect
        }
        if (!visible || !reveal.needsAnimation()) return@LaunchedEffect
        if (reveal.startIfNeeded()) details.snapTo(0f)
        details.animateTo(1f, tween(280, easing = LinearOutSlowInEasing))
        reveal.finish()
    }
    return remember(account, details) {
        ProfileMotion(
            account = Modifier.graphicsLayer {
                val t = account.value
                alpha = 0.50f + 0.50f * t
                translationY = 6.dp.toPx() * (1f - t)
            },
            details = Modifier.graphicsLayer {
                val t = details.value
                alpha = 0.18f + 0.82f * t
                translationY = 10.dp.toPx() * (1f - t)
            },
        )
    }
}
