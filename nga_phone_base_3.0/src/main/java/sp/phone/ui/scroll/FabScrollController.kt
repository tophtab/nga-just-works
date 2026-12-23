package sp.phone.ui.scroll

/** Presentation-only visibility policy; positive consumed Y means browsing downward. */
class FabScrollController(
    private val actionAvailable: Boolean,
    listener: Listener?,
) : AutoCloseable, FabScrollPreferenceBinding.Target {

    fun interface Listener {
        fun onVisibilityChanged(visible: Boolean)
    }

    private var listener: Listener? = listener
    private var owner: Any? = null
    private var enabled: Boolean = false
    private var visible: Boolean = actionAvailable
    private var closed: Boolean = false

    fun isVisible(): Boolean = visible

    override fun setEnabled(enabled: Boolean) {
        if (closed || this.enabled == enabled) return
        this.enabled = enabled
        reset()
    }

    /** Identity, not equality: a detached page may never mutate the active page's FAB. */
    fun setOwner(owner: Any?) {
        if (closed || this.owner === owner) return
        this.owner = owner
        reset()
    }

    fun reset() {
        if (closed) return
        setVisible(actionAvailable)
    }

    fun onScroll(
        owner: Any?,
        consumedY: Float,
        userInput: Boolean,
        atTop: Boolean,
        refreshing: Boolean,
    ) {
        if (closed || owner == null || owner !== this.owner) return
        if (atTop || refreshing) {
            reset()
            return
        }
        if (!enabled || !actionAvailable) return
        if (consumedY.isNaN() || consumedY.isInfinite()) return
        if (!userInput) return
        // Each event stands alone: small deltas never accumulate into a hide.
        if (consumedY > SCROLL_AXIS_VERTICAL) {
            setVisible(false)
        } else if (consumedY < -SCROLL_AXIS_VERTICAL) {
            setVisible(true)
        }
    }

    private fun setVisible(visible: Boolean) {
        if (this.visible == visible) return
        this.visible = visible
        listener?.onVisibilityChanged(visible)
    }

    override fun close() {
        closed = true
        owner = null
        listener = null
    }

    companion object {
        /** Same per-event pixel threshold the classic scroll behavior used. */
        private const val SCROLL_AXIS_VERTICAL = 10f
    }
}
