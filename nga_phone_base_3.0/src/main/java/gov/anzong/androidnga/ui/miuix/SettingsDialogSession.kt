package gov.anzong.androidnga.ui.miuix

import java.util.concurrent.atomic.AtomicLong

/** Transient draft for one editor; never Parcelable, persisted, logged or reused after close. */
class SettingsDialogSession(
    initialText: String,
    selectedOption: Int,
    confirmation: Confirmation,
    onCancel: Runnable?,
) {
    fun interface Confirmation {
        /** False means validation failed: keep the editor and its draft open. */
        fun confirm(text: String, selectedOption: Int): Boolean
    }

    val id: Long = NEXT_ID.incrementAndGet()

    private var _text: String = initialText
    private var _selectedOption: Int = selectedOption
    private var confirmation: Confirmation? = confirmation
    private var onCancel: Runnable? = onCancel
    private var confirming = false

    var isOpen: Boolean = true
        private set

    var text: String
        get() = _text
        set(value) {
            if (isOpen) _text = value
        }

    var selectedOption: Int
        get() = _selectedOption
        set(value) {
            if (isOpen) _selectedOption = value
        }

    fun confirm(): Boolean {
        if (!isOpen || confirming) return false
        confirming = true
        return try {
            val callback = confirmation ?: return false
            if (!callback.confirm(_text, _selectedOption)) return false
            close()
            true
        } finally {
            confirming = false
        }
    }

    fun cancel(): Boolean {
        if (!isOpen || confirming) return false
        val callback = onCancel
        close()
        callback?.run()
        return true
    }

    private fun close() {
        isOpen = false
        _text = ""
        confirmation = null
        onCancel = null
    }

    companion object {
        private val NEXT_ID = AtomicLong()
    }
}
