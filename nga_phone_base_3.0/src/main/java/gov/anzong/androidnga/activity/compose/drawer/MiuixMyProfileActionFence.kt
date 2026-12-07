package gov.anzong.androidnga.activity.compose.drawer

/** UI action generations are separate from request generations and editor-return identity. */
internal class MiuixMyProfileActionFence(
    private val readState: () -> MiuixMyProfileState,
    private val readOwner: () -> MiuixMyProfileOwner?,
) {
    internal enum class Action { AI, BLACKLIST, TOPICS, REPLIES, AVATAR, BROWSER, COPY, REFRESH, SIGNATURE }
    internal class Lease internal constructor(
        internal val fence: MiuixMyProfileActionFence,
        internal val owner: MiuixMyProfileOwner,
        internal val ownerKey: Any,
        internal val generation: Long,
    )
    internal class EditTicket internal constructor(
        internal val lease: Lease,
        internal val action: Action,
        internal val editGeneration: Long,
    )

    private var active = false
    private var started = false
    private var disposed = false
    private var generation = 0L
    private var editGeneration = 0L
    var onRevoked: () -> Unit = {}

    fun setHost(active: Boolean, started: Boolean) {
        if (disposed || this.active == active && this.started == started) return
        if (!active) editGeneration++
        this.active = active
        this.started = started
        revoke()
    }

    fun revoke() {
        generation++ // Before dismissing a dialog, whose callback could run inline.
        onRevoked()
    }

    fun capture(): Lease? {
        val state = readState()
        val owner = state.owner ?: return null
        if (disposed || !active || !started || !owner.sameSession(readOwner())) return null
        return Lease(this, owner, state.ownerKey, generation)
    }

    fun current(lease: Lease): MiuixMyProfileState? {
        val state = readState()
        return state.takeIf {
            !disposed && active && started && lease.fence === this && generation == lease.generation &&
                state.ownerKey === lease.ownerKey && lease.owner.sameSession(state.owner) &&
                lease.owner.sameSession(readOwner())
        }
    }

    fun guard(lease: Lease, action: Action, block: (MiuixMyProfileState) -> Unit): () -> Unit = {
        current(lease)?.takeIf { action in selection(it) }?.let(block)
    }

    fun beginEdit(lease: Lease, action: Action): EditTicket? =
        current(lease)?.takeIf { action in selection(it) && action in listOf(Action.SIGNATURE, Action.AVATAR) }
            ?.let { EditTicket(lease, action, ++editGeneration) }

    /** An editor legitimately stops its host. Accept only its exact owner, never its old UI lease. */
    fun acceptsResult(ticket: EditTicket, resultCode: Int, hasPayload: Boolean): Boolean {
        val state = readState()
        val lease = ticket.lease
        val code = if (ticket.action == Action.AVATAR) 123 else -1 // Actual legacy editor result codes.
        val accepted = !disposed && active && lease.fence === this && ticket.editGeneration == editGeneration &&
            state.ownerKey === lease.ownerKey && lease.owner.sameSession(state.owner) &&
            lease.owner.sameSession(readOwner()) && resultCode == code && hasPayload
        if (accepted) editGeneration++ // Consume once, including duplicate ActivityResult deliveries.
        return accepted
    }

    fun dispose() {
        if (disposed) return
        disposed = true
        editGeneration++
        revoke()
        onRevoked = {}
    }

    companion object {
        /** Self-only destination: no other-user message action or permanently hidden share. */
        fun selection(state: MiuixMyProfileState): List<Action> {
            val owner = state.owner ?: return emptyList()
            val loaded = !state.loading && state.details?.uid == owner.uid
            return buildList {
                if (loaded) addAll(listOf(Action.AI, Action.BLACKLIST, Action.TOPICS, Action.REPLIES, Action.AVATAR))
                addAll(listOf(Action.BROWSER, Action.COPY))
                if (!state.loading) add(Action.REFRESH)
                if (loaded) add(Action.SIGNATURE) // Inline, not a second Shell menu entry.
            }
        }
    }
}
