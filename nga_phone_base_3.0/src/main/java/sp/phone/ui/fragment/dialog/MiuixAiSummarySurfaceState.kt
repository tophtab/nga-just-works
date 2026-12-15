package sp.phone.ui.fragment.dialog

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import sp.phone.ai.summary.SummaryController

/** Transient presentation only. The existing SummaryController owns requests and copy text. */
class MiuixAiSummarySurfaceState {
    var show by mutableStateOf(true)
        private set
    var result by mutableStateOf<SummaryController.State?>(null)
        private set
    var reasoningExpanded by mutableStateOf(false)
        private set
    private var shown = false
    private var dismissNotified = false
    private var finished = false

    val loading: Boolean get() = result?.status == SummaryController.Status.LOADING
    val canRetry: Boolean get() = show && !loading
    val canCopy: Boolean get() = show && !result?.copyText.isNullOrEmpty()

    fun update(value: SummaryController.State) {
        if (!show) return
        result = value
        if (value.reasoning.isEmpty()) reasoningExpanded = false
    }

    fun markShown(): Boolean {
        if (!show || shown) return false
        shown = true
        return true
    }

    fun toggleReasoning() {
        if (show && !result?.reasoning.isNullOrEmpty()) reasoningExpanded = !reasoningExpanded
    }

    fun retry(action: Runnable) {
        if (!canRetry) return
        reasoningExpanded = false
        action.run()
    }

    fun copy(action: Runnable) {
        if (canCopy) action.run()
    }

    fun requestDismiss() { show = false }

    fun notifyDismissOnce(action: Runnable) {
        if (dismissNotified) return
        dismissNotified = true
        requestDismiss()
        action.run()
    }

    fun finishDismiss(cleanup: Runnable) {
        if (show || finished) return
        finished = true
        result = null
        reasoningExpanded = false
        cleanup.run()
    }
}
