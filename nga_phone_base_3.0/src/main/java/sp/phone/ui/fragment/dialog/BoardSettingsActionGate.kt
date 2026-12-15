package sp.phone.ui.fragment.dialog

/** Main-thread action ownership, independent of presentation or Android restoration. */
internal class BoardSettingsActionGate(closing: Boolean = false) {
    var show = !closing
        private set
    private var submitting = false
    private var finished = false

    fun submit(action: () -> Boolean): Boolean {
        if (!show || submitting) return false
        submitting = true
        return try {
            val success = action()
            if (success) show = false
            success
        } finally {
            submitting = false
        }
    }

    fun requestDismiss() { show = false }

    fun finishDismiss(cleanup: () -> Unit) {
        if (show || finished) return
        finished = true
        cleanup()
    }
}
