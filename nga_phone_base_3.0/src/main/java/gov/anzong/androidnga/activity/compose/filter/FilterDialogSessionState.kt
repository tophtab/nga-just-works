package gov.anzong.androidnga.activity.compose.filter

/** Exactly one decision per visible dialog. A new dialog object has its own gate. */
internal class FilterDialogSessionState {
    private var closed = false
    private var finished = false
    fun requestClose(): Boolean {
        if (closed) return false
        closed = true
        return true
    }
    fun isOpen(): Boolean = !closed

    fun finishClose(cleanup: () -> Unit) {
        if (!closed || finished) return
        finished = true
        cleanup()
    }
}
