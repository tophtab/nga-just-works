package sp.phone.view

import java.util.function.IntSupplier

/** One view's unfinished initial-loading occasion, independent of Android callbacks. */
class LoadingTipState {

    private var selected: Boolean = false
    private var currentTip: Int = 0

    fun update(
        loadingVisible: Boolean,
        hostResumed: Boolean,
        visibleToUser: Boolean,
        chooseTip: IntSupplier,
    ): Int {
        if (!loadingVisible) {
            reset()
            return 0
        }
        if (!hostResumed || !visibleToUser) {
            return 0
        }
        if (!selected) {
            currentTip = chooseTip.asInt
            selected = true
        }
        return currentTip
    }

    fun reset() {
        selected = false
        currentTip = 0
    }
}
