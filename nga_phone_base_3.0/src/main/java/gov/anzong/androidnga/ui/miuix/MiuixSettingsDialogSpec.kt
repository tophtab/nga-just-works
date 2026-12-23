package gov.anzong.androidnga.ui.miuix

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Ephemeral settings dialog request. Fields and callbacks are deliberately not saveable. */
class MiuixSettingsDialogSpec(
    val title: String,
    initialText: String = "",
    val hint: String = "",
    val multiline: Boolean = false,
    val secret: Boolean = false,
    options: List<String> = emptyList(),
    selectedOption: Int = -1,
    inputOption: Int = -1,
    val inlineInput: Boolean = false,
    confirmation: SettingsDialogSession.Confirmation,
    onCancel: Runnable = Runnable {},
) {
    internal val session = SettingsDialogSession(initialText, selectedOption, confirmation, onCancel)
    val id: Long get() = session.id
    var show by mutableStateOf(true)
        private set
    var options by mutableStateOf(options.toList())
        private set
    var selectedOption by mutableIntStateOf(selectedOption)
        private set
    var inputOption by mutableIntStateOf(inputOption)
        private set
    var status by mutableStateOf("")
    var error by mutableStateOf("")
    var uriInput by mutableStateOf(false)
    internal var focusRequest by mutableIntStateOf(0)
        private set
    private var onOptionChange: ((Int) -> Unit)? = null

    fun setOnOptionChange(listener: (Int) -> Unit) { onOptionChange = listener }

    /** Discovery may change rows, but must not overwrite the draft or move its cursor. */
    fun updateOptions(values: List<String>, selected: Int, input: Int, status: String) {
        if (!show || !session.isOpen) return
        options = values.toList()
        selectedOption = selected
        inputOption = input
        session.selectedOption = selected
        this.status = status
    }

    internal fun select(index: Int, requestFocus: Boolean) {
        if (!show || !session.isOpen || index !in options.indices) return
        selectedOption = index
        session.selectedOption = index
        error = ""
        onOptionChange?.invoke(index)
        if (requestFocus && index == inputOption) focusRequest++
    }

    internal fun accept(text: String): Boolean {
        if (!show) return false
        session.text = text
        if (!session.confirm()) return false
        show = false
        onOptionChange = null
        return true
    }

    /** Outside, back, negative action and lifecycle cleanup all use the same one-shot close. */
    fun dismiss() {
        if (!show) return
        show = false
        onOptionChange = null
        session.cancel()
    }
}
