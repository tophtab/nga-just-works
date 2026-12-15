package sp.phone.ui.fragment.dialog

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.function.BooleanSupplier

/** Fragment-owned, transient draft. A request never restarts merely because the view recomposes. */
class MiuixInputDialogState {
    val input = TextFieldState()
    var show by mutableStateOf(true)
        private set
    var busy by mutableStateOf(false)
        private set
    var page by mutableStateOf(true)
        private set
    var anonymous by mutableStateOf(false)
    var invalid by mutableStateOf(false)
    private var initialized = false
    private var finished = false

    fun initializeGoto(maxPage: Int, maxFloor: Int, canPage: Boolean) {
        if (initialized) return
        initialized = true
        selectPage(canPage, maxPage, maxFloor)
    }

    fun selectPage(value: Boolean, maxPage: Int, maxFloor: Int) {
        if (!show || busy) return
        page = value
        invalid = false
        input.setTextAndPlaceCursorAtEnd((if (value) maxOf(1, maxPage) else maxOf(0, maxFloor)).toString())
    }

    /** Accepted sync actions close; async comment sends wait for the existing success callback. */
    fun performAction(closeOnAccepted: Boolean, action: BooleanSupplier) {
        if (!show || busy) return
        busy = true
        val accepted = try { action.asBoolean } catch (error: Throwable) {
            busy = false
            throw error
        }
        if (!accepted) busy = false
        else if (closeOnAccepted) requestDismiss()
    }

    fun finishRequest() { busy = false }
    fun requestDismiss() { show = false }

    /** Cancel/back/outside and completion all converge here, with one Fragment removal. */
    fun finishDismiss(cleanup: Runnable) {
        if (show || finished) return
        finished = true
        cleanup.run()
    }
}
