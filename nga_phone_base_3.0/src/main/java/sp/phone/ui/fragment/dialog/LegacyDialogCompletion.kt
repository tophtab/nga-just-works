package sp.phone.ui.fragment.dialog

import java.util.concurrent.atomic.AtomicBoolean

/** Single-result / single-release policy shared by the six legacy Miuix routes. No Android state. */
class LegacyDialogCompletion(private val cancelable: Boolean) {
    private val open = AtomicBoolean(true)
    private val finished = AtomicBoolean(false)

    fun isOpen(): Boolean = open.get()

    fun confirm(action: Runnable?): Boolean = complete(action)

    fun cancel(action: Runnable?): Boolean = cancelable && complete(action)

    /** An absent owner must settle a pending WebView JS result even for a non-cancelable alert. */
    fun cancelForHost(action: Runnable?): Boolean = complete(action)

    /** Fragment view recreation is not a user choice and must not remove the restored fragment. */
    fun dismissSilently(): Boolean = complete(null)

    private fun complete(action: Runnable?): Boolean {
        if (!open.compareAndSet(true, false)) return false
        action?.run()
        return true
    }

    fun finishDismiss(release: Runnable?): Boolean {
        if (isOpen() || !finished.compareAndSet(false, true)) return false
        release?.run()
        return true
    }

    companion object {
        @JvmStatic
        fun clampProgress(progress: Int): Int = progress.coerceIn(0, 100)
    }
}
