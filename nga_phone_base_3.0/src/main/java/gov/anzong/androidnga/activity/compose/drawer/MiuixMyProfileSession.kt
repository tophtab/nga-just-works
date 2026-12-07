package gov.anzong.androidnga.activity.compose.drawer

/** Settles an account notification batch before the existing task reads global request cookies. */
internal class MiuixMyProfileSession(
    private val controller: MiuixMyProfileController,
    private val readOwner: () -> MiuixMyProfileOwner?,
    private val enqueue: (() -> Unit) -> MiuixMyProfileCancel,
) {
    private var started = false
    private var active = true
    private var disposed = false
    private var generation = 0L
    private var scheduled: MiuixMyProfileCancel? = null
    private var editedOwnerKey: Any? = null

    /** Page visibility is not a lifecycle stop: retain only this owner's loaded snapshot. */
    fun setActive(value: Boolean) {
        if (disposed || active == value) return
        active = value
        if (value) {
            accountsChanged()
        } else {
            cancelScheduled()
            controller.deactivate()
        }
    }

    fun start() {
        if (disposed) return
        started = true
        accountsChanged()
    }

    fun accountsChanged() {
        if (disposed) return
        // Never wait for a frame/post to remove another account's content.
        controller.select(readOwner())
        settle(force = false)
    }

    private fun cancelScheduled() {
        generation++
        scheduled?.cancel()
        scheduled = null
    }

    private fun settle(force: Boolean) {
        cancelScheduled()
        if (!started || !active) return
        val ticket = generation
        var delivered = false
        val request = enqueue {
            delivered = true
            if (ticket == generation && started && active && !disposed) {
                scheduled = null
                // active-index may have fired before activeUser was assigned; re-read the
                // independent list/index snapshot only after that notification batch settles.
                controller.select(readOwner())
                val edited = editedOwnerKey === controller.state.ownerKey
                editedOwnerKey = null
                controller.load(force || edited)
            }
        }
        if (!delivered && ticket == generation) scheduled = request else request.cancel()
    }

    fun stop() {
        started = false
        cancelScheduled()
        controller.stop()
    }

    fun dispose() {
        stop()
        disposed = true
        controller.select(null)
    }

    /** Result can arrive before ON_START. Keep its forced refresh scoped to the same owner. */
    fun refreshAfterEdit() {
        if (disposed) return
        controller.select(readOwner())
        editedOwnerKey = controller.state.ownerKey
        settle(force = false)
    }

    fun refresh() {
        if (disposed) return
        controller.select(readOwner())
        settle(force = true)
    }
}
