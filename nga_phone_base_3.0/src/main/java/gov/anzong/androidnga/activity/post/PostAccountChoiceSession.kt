package gov.anzong.androidnga.activity.post

import java.util.function.IntConsumer

/** One selection or cancellation per mounted account chooser; never stores credentials. */
class PostAccountChoiceSession(private val count: Int) {
    private enum class Phase { OPEN, CLOSING, CLOSED }

    private var phase: Phase = Phase.OPEN

    init {
        require(count >= 0) { "Negative account count" }
    }

    val isOpen: Boolean
        get() = phase == Phase.OPEN

    fun choose(index: Int, apply: IntConsumer): Boolean {
        if (!isOpen || index < 0 || index >= count) return false
        phase = Phase.CLOSING
        apply.accept(index)
        return true
    }

    fun requestDismiss(): Boolean {
        if (!isOpen) return false
        phase = Phase.CLOSING
        return true
    }

    fun finishDismiss(cleanup: Runnable) {
        if (phase != Phase.CLOSING) return
        phase = Phase.CLOSED
        cleanup.run()
    }
}
