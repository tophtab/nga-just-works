package gov.anzong.androidnga.ui.miuix

import android.content.Context
import android.content.ContextWrapper
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.FragmentActivity
import androidx.navigationevent.setViewTreeNavigationEventDispatcherOwner

/** Shared DecorView overlay host helpers for Miuix floating windows inside nga_phone_base_3.0. */
internal object MiuixDecorOverlayHost {

    fun createComposeView(
        activity: FragmentActivity,
        context: Context = activity,
        content: (@Composable () -> Unit)? = null,
    ): ComposeView = ComposeView(context).apply {
        id = View.generateViewId()
        isSaveEnabled = false
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setViewTreeNavigationEventDispatcherOwner(activity)
        if (content != null) setContent(content)
    }

    fun attach(activity: FragmentActivity, view: View): ViewGroup? {
        if (view.parent != null) return view.parent as? ViewGroup
        activity.initializeViewTreeOwners()
        val decor = activity.window.decorView as? ViewGroup ?: return null
        decor.addView(
            view,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        return decor
    }

    fun detach(view: View?, expectedParent: ViewGroup? = null) {
        if (view == null) return
        (view as? ComposeView)?.disposeComposition()
        val parent = expectedParent ?: (view.parent as? ViewGroup)
        if (parent != null && view.parent === parent) {
            parent.removeView(view)
        }
    }
}

internal tailrec fun Context.fragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> {
        val base = baseContext.takeUnless { it === this } ?: return null
        base.fragmentActivity()
    }
    else -> null
}
