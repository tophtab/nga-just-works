package com.justwent.androidnga.bu.login

/** Keeps exit-animation text, but releases the JavaScript callbacks as soon as a request settles. */
class LoginConfirmationSession(
    val message: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    constructor(message: String, onConfirm: Runnable, onCancel: Runnable) : this(
        message = message,
        onConfirm = onConfirm::run,
        onCancel = onCancel::run,
    )

    private var onConfirm: (() -> Unit)? = onConfirm
    private var onCancel: (() -> Unit)? = onCancel
    private var open = true

    fun confirm(): Boolean = complete(true)

    fun cancel(): Boolean = complete(false)

    private fun complete(confirmed: Boolean): Boolean {
        if (!open) return false
        open = false
        val callback = if (confirmed) onConfirm else onCancel
        onConfirm = null
        onCancel = null
        callback?.invoke()
        return true
    }
}
