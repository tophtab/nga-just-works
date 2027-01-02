package gov.anzong.androidnga.activity.compose.filter

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue

/** Only a live editor may be restored. Exit animations and pending removals are transient. */
internal class FilterDialogSessionState(
    val users: Boolean,
    val original: String? = null,
    val removal: List<RuleEntry> = emptyList(),
    uid: String = "",
    text: String = original.orEmpty(),
) {
    val uid = TextFieldState(uid)
    val text = TextFieldState(text)
    var open by mutableStateOf(true)
        private set
    private var finished = false

    fun requestClose(): Boolean {
        if (!open) return false
        open = false
        return true
    }

    fun finishClose(cleanup: () -> Unit) {
        if (open || finished) return
        finished = true
        cleanup()
    }

    companion object {
        val Saver = listSaver<FilterDialogSessionState?, Any>(
            save = { state ->
                if (state == null || !state.open || state.removal.isNotEmpty()) emptyList()
                else listOf(state.users, state.original != null, state.original.orEmpty(),
                    state.uid.text.toString(), state.text.text.toString())
            },
            restore = { parts ->
                FilterDialogSessionState(parts[0] as Boolean, (parts[2] as String).takeIf { parts[1] == true },
                    uid = parts[3] as String, text = parts[4] as String)
            },
        )
    }
}
