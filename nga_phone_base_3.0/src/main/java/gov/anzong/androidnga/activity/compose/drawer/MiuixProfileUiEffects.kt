package gov.anzong.androidnga.activity.compose.drawer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import gov.anzong.androidnga.base.util.ToastUtils

/** UI publication only. The existing controller, session and action fence retain business ownership. */
@Composable
internal fun MiuixProfileActionEffects(
    state: MiuixMyProfileState,
    active: Boolean,
    started: Boolean,
    publish: () -> Unit,
    cacheAvatar: () -> Unit = {},
) {
    // This runtime provides the official keyed SideEffect overload; synchronous publication
    // needs neither a coroutine job nor a hand-written previous-state owner.
    SideEffect(state, active, started) {
        if (active && started) {
            publish()
            cacheAvatar()
        }
    }
}

/** Transient action feedback only: null resets never enqueue a toast or mutate the page layout. */
internal fun showMiuixProfileFeedback(message: String?) {
    emitMiuixProfileFeedback(message, ToastUtils::show)
}

internal fun emitMiuixProfileFeedback(message: String?, show: (String) -> Unit) {
    if (!message.isNullOrBlank()) show(message)
}
