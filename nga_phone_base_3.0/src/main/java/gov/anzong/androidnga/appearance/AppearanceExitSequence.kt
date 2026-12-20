package gov.anzong.androidnga.appearance

/** One appearance-exit transaction; Android owns the actual animation and task boundaries. */
class AppearanceExitSequence(private val port: Port) {
    interface Port {
        fun exitStarted()
        fun animate(done: Runnable)
        fun closeOriginTask()
        fun applySavedStyle()
        fun styleCommitted() {}
        fun canSyncAliases(): Boolean
        fun syncAliases(): Boolean
        fun exitFinished()
    }

    private val awaiting = HashSet<Any?>()
    private var exiting = false
    private var removing = false
    private var removalAccepted = false
    private var aliasesPending = false
    private var generation = 0L

    val isExiting: Boolean
        get() = exiting

    fun hasPendingAliases(): Boolean = aliasesPending

    fun hasPendingRemoval(): Boolean = removalAccepted

    /** A deadline releases input, but cannot undo an already accepted task removal. */
    fun timeout() {
        if (!exiting) return
        if (!removalAccepted) {
            abort()
            return
        }
        // Android may deliver destruction after the watchdog. Keep the captured barrier:
        // discarding it strands the old rendered style in this still-running process.
        exiting = false
        ++generation
        finishPortSafely()
    }

    fun request(activities: Collection<*>) {
        // An accepted removal remains the barrier even after timeout releases visuals.
        // Another switch is persisted already and will be picked up by this final commit.
        if (exiting || removalAccepted) return
        awaiting.clear()
        awaiting.addAll(activities)
        exiting = true
        removing = false
        removalAccepted = false
        val request = ++generation
        try {
            port.exitStarted()
            port.animate(Runnable { animationFinished(request) })
        } catch (_: RuntimeException) {
            abort()
        }
    }

    private fun animationFinished(request: Long) {
        if (!exiting || removing || generation != request) return
        removing = true
        try {
            port.closeOriginTask()
            removalAccepted = true
            finishIfDestroyed()
        } catch (_: RuntimeException) {
            // The old alias is the safe fallback. Never disable it after a failed removal.
            abort()
        }
    }

    fun destroyed(activity: Any?) {
        if ((!exiting && !removalAccepted) || !awaiting.remove(activity)) return
        if (awaiting.isEmpty() && !removing) {
            animationFinished(generation)
        } else {
            finishIfDestroyed()
        }
    }

    private fun finishIfDestroyed() {
        if (!removalAccepted || awaiting.isNotEmpty()) return
        val finishExit = exiting
        removalAccepted = false
        try {
            port.applySavedStyle()
            aliasesPending = true
        } catch (_: RuntimeException) {
            // Do not change a launcher when appearance application itself was not confirmed.
            aliasesPending = false
        } finally {
            exiting = false
            removing = false
            ++generation
        }
        retryAliasesWhenSafe()
        if (finishExit) {
            finishPortSafely()
        } else {
            try {
                port.styleCommitted()
            } catch (_: RuntimeException) {
                /* The late task removal is already committed. */
            }
        }
    }

    fun retryAliasesWhenSafe() {
        if (!aliasesPending || exiting || removalAccepted) return
        try {
            if (port.canSyncAliases()) {
                aliasesPending = !port.syncAliases()
            }
        } catch (_: RuntimeException) {
            // Retry on a later Activity boundary; startup also reconciles the saved style.
        }
    }

    private fun abort() {
        exiting = false
        removing = false
        removalAccepted = false
        awaiting.clear()
        ++generation
        finishPortSafely()
    }

    private fun finishPortSafely() {
        try {
            port.exitFinished()
        } catch (_: RuntimeException) {
            /* The sequence gate is already released. */
        }
    }
}
