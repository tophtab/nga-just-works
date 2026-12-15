package sp.phone.ui.fragment.dialog

import android.content.Context
import android.content.ContextWrapper
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.navigationevent.setViewTreeNavigationEventDispatcherOwner
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.isMiuixHost
import sp.phone.ai.summary.SummaryController

/** Attached, transient owner for the official Miuix window. No native dialog is created here. */
class MiuixAiSummarySurface private constructor(
    private val activity: FragmentActivity,
    private val title: String,
    private val onRetry: Runnable,
    private val onCopy: Runnable,
    private val onDismiss: Runnable,
) {
    private val state = MiuixAiSummarySurfaceState()
    private var host: ComposeView? = null
    private var parent: ViewGroup? = null
    private val lifecycleObserver = object : DefaultLifecycleObserver {
        override fun onStop(owner: LifecycleOwner) {
            // No animation needs to survive a stopped host; cancel and release the plaintext now.
            state.notifyDismissOnce(onDismiss)
            state.finishDismiss(Runnable { detach() })
        }
        override fun onDestroy(owner: LifecycleOwner) {
            state.notifyDismissOnce(onDismiss)
            state.finishDismiss(Runnable { detach() })
        }
    }

    fun show() {
        if (!state.show || host != null || activity.isFinishing || activity.isDestroyed) return
        val decor = activity.window.decorView as? ViewGroup ?: return
        activity.initializeViewTreeOwners()
        val view = ComposeView(activity).apply {
            id = View.generateViewId()
            isSaveEnabled = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setViewTreeNavigationEventDispatcherOwner(activity)
            setContent {
                NgaMiuixTheme {
                    LaunchedEffect(Unit) {
                        if (state.markShown()) state.retry(onRetry)
                    }
                    MiuixAiSummarySheet(
                        title = title,
                        state = state,
                        onRetry = { state.retry(onRetry) },
                        onCopy = { state.copy(onCopy) },
                        onDismiss = { state.notifyDismissOnce(onDismiss) },
                        onDismissFinished = { state.finishDismiss(Runnable { detach() }) },
                    )
                }
            }
        }
        parent = decor
        host = view
        decor.addView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        activity.lifecycle.addObserver(lifecycleObserver)
    }

    fun isShowing(): Boolean = state.show && host?.isAttachedToWindow == true

    fun render(value: SummaryController.State) { state.update(value) }

    fun collapseReasoning() {
        if (state.reasoningExpanded) state.toggleReasoning()
    }

    fun dismiss() {
        state.requestDismiss()
        // A surface never attached cannot receive an animation-finished callback.
        if (host == null) state.finishDismiss(Runnable { detach() })
    }

    private fun detach() {
        activity.lifecycle.removeObserver(lifecycleObserver)
        host?.let { view ->
            view.disposeComposition()
            if (view.parent === parent) parent?.removeView(view)
        }
        host = null
        parent = null
    }

    companion object {
        /** Select once from the Activity's actual appearance, not an independently changing global flag. */
        @JvmStatic
        fun create(context: Context, title: String, onRetry: Runnable, onCopy: Runnable, onDismiss: Runnable): MiuixAiSummarySurface? {
            val activity = context.fragmentActivity() ?: return null
            return if (isMiuixHost(activity)) MiuixAiSummarySurface(activity, title, onRetry, onCopy, onDismiss) else null
        }

        private fun Context.fragmentActivity(): FragmentActivity? = when (this) {
            is FragmentActivity -> this
            is ContextWrapper -> baseContext.takeUnless { it === this }?.fragmentActivity()
            else -> null
        }
    }
}
