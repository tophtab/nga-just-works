package sp.phone.mvp.presenter

/**
 * Android-free request state for one article page.
 */
class ArticlePageRequestState {

    enum class State {
        IDLE,
        PREFETCHING,
        FOREGROUND_LOADING,
        READY,
    }

    enum class ForegroundLoadDecision {
        START,
        WAIT_FOR_PREFETCH,
        SHOW_READY_DATA,
        NONE,
    }

    var state: State = State.IDLE
        private set

    var isPrefetchPromotedToForeground: Boolean = false
        private set

    fun beginPrefetch(): Boolean {
        if (state != State.IDLE) {
            return false
        }
        state = State.PREFETCHING
        isPrefetchPromotedToForeground = false
        return true
    }

    fun requestForegroundLoad(explicitRefresh: Boolean): ForegroundLoadDecision {
        if (state == State.PREFETCHING) {
            isPrefetchPromotedToForeground = true
            return ForegroundLoadDecision.WAIT_FOR_PREFETCH
        }
        if (state == State.FOREGROUND_LOADING) {
            return ForegroundLoadDecision.NONE
        }
        if (!explicitRefresh && state == State.READY) {
            return ForegroundLoadDecision.SHOW_READY_DATA
        }
        state = State.FOREGROUND_LOADING
        isPrefetchPromotedToForeground = false
        return ForegroundLoadDecision.START
    }

    fun completePrefetch(): Boolean {
        if (state != State.PREFETCHING) {
            return false
        }
        val wasPromoted = isPrefetchPromotedToForeground
        state = State.READY
        isPrefetchPromotedToForeground = false
        return wasPromoted
    }

    fun failPrefetch(): Boolean {
        if (state != State.PREFETCHING) {
            return false
        }
        val wasPromoted = isPrefetchPromotedToForeground
        state = State.IDLE
        isPrefetchPromotedToForeground = false
        return wasPromoted
    }

    fun movePrefetchToBackground(): Boolean {
        if (state != State.PREFETCHING) {
            return false
        }
        val wasPromoted = isPrefetchPromotedToForeground
        isPrefetchPromotedToForeground = false
        return wasPromoted
    }

    fun completeForegroundLoad() {
        if (state == State.FOREGROUND_LOADING) {
            state = State.READY
        }
    }

    fun failForegroundLoad(hasData: Boolean) {
        if (state == State.FOREGROUND_LOADING) {
            state = if (hasData) State.READY else State.IDLE
        }
    }

    fun reset() {
        state = State.IDLE
        isPrefetchPromotedToForeground = false
    }
}
