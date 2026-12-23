package com.justwen.androidnga.ui.compose.miuix

/** Single-use decision and completion gate. It does not own callbacks or an Android lifecycle. */
internal class ConfirmationDecision {
    enum class Action { CONFIRM, NEGATIVE, CANCEL, DISPOSED }

    var action: Action? = null
        private set

    private var finished: Boolean = false

    fun choose(next: Action): Boolean {
        if (action != null || finished) return false
        action = next
        return true
    }

    fun finish(): Boolean {
        if (action == null || finished) return false
        finished = true
        return true
    }

    /** Owner teardown is not a user confirmation or cancellation. */
    fun dispose(): Boolean {
        if (finished) return false
        if (action == null) action = Action.DISPOSED
        finished = true
        return true
    }
}
