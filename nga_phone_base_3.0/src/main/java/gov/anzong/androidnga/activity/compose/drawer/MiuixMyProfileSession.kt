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
    private var forcedOwnerKey: Any? = null

    /** Pre-composed home tabs share one owner request. Visibility fences actions, not the warm-up. */
    private val canLoad get() = started && (active || controller.hasSelfProfileCache)

    fun setActive(value: Boolean) {
        if (disposed || active == value) return
        active = value
        if (value) {
            controller.clearFailedWarmup()
            accountsChanged()
        } else if (!controller.hasSelfProfileCache) {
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
        if (!canLoad) return
        val ticket = generation
        var delivered = false
        val request = enqueue {
            delivered = true
            if (ticket == generation && canLoad && !disposed) {
                scheduled = null
                // active-index may have fired before activeUser was assigned; re-read the
                // independent list/index snapshot only after that notification batch settles.
                controller.select(readOwner())
                val requested = forcedOwnerKey === controller.state.ownerKey
                forcedOwnerKey = null
                // A self hit remains valid until explicit invalidation; public routes are never warmed.
                if (force || requested || controller.state.details == null || controller.hasSelfProfileCache)
                    controller.load(force || requested)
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
        forcedOwnerKey = null
        controller.dispose()
    }

    /** Result can arrive before ON_START. Keep its forced refresh scoped to the same owner. */
    fun refreshAfterEdit() {
        if (disposed) return
        controller.select(readOwner())
        controller.invalidateDetails()
        forcedOwnerKey = controller.state.ownerKey
        settle(force = false)
    }

    fun refresh() {
        if (disposed) return
        controller.select(readOwner())
        if (controller.hasSelfProfileCache) {
            controller.prepareRefresh()
            // Preserve explicit intent across STOP and same-owner index/list re-emissions.
            forcedOwnerKey = controller.state.ownerKey
            settle(force = false)
        } else {
            settle(force = true)
        }
    }
}
