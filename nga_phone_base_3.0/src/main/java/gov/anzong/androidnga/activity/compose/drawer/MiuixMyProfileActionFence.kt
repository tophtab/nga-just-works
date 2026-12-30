package gov.anzong.androidnga.activity.compose.drawer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue

/** UI action generations are separate from request generations and editor-return identity. */
internal class MiuixMyProfileActionFence(
    private val readState: () -> MiuixMyProfileState,
    private val readOwner: () -> MiuixMyProfileOwner?,
) {
    internal enum class Action { AI, MESSAGE, BLACKLIST, TOPICS, REPLIES, AVATAR, BROWSER, COPY, REFRESH, SIGNATURE }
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
    private var generation by mutableLongStateOf(0L)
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

    fun stateSnapshot(): MiuixMyProfileState = readState()
    fun matchesCurrentOwner(owner: MiuixMyProfileOwner?): Boolean = owner?.sameSession(readOwner()) == true

    fun capture(): Lease? {
        val state = readState()
        val owner = state.owner ?: return null
        val currentOwner = readOwner()
        val validCurrentOwner = owner.sameSession(currentOwner) ||
            state.target != null && owner.uid.isEmpty() && currentOwner?.uid.isNullOrEmpty()
        if (disposed || !active || !started || !validCurrentOwner) return null
        return Lease(this, owner, state.ownerKey, generation)
    }

    fun current(lease: Lease): MiuixMyProfileState? {
        val state = readState()
        val currentOwner = readOwner()
        val validCurrentOwner = lease.owner.sameSession(currentOwner) ||
            state.target != null && lease.owner.uid.isEmpty() && currentOwner?.uid.isNullOrEmpty()
        return state.takeIf {
            !disposed && active && started && lease.fence === this && generation == lease.generation &&
                state.ownerKey === lease.ownerKey && lease.owner.sameSession(state.owner) &&
                validCurrentOwner
        }
    }

    fun bindHomeLinks(
        state: MiuixMyProfileState,
        onProfileLink: ((MiuixProfileLink) -> Unit)?,
    ): (MiuixProfileLink) -> Unit {
        if (state.target != null || onProfileLink == null) return {}
        if (state.owner == null) {
            // Observe even offscreen: guests publish no inline entries to trigger a rebind on activation.
            val visit = generation
            val ownerKey = state.ownerKey
            return { link ->
                val current = readState()
                if (link == MiuixProfileLink.Cache && !disposed && active && started && generation == visit &&
                    current.ownerKey === ownerKey && current.owner == null && current.target == null && readOwner() == null
                ) {
                    onProfileLink(link)
                }
            }
        }
        val lease = capture()?.takeIf { it.ownerKey === state.ownerKey } ?: return {}
        return { link ->
            current(lease)?.takeIf { it.target == null }?.let { onProfileLink(link) }
        }
    }

    fun guard(lease: Lease, action: Action, alreadyBlocked: Boolean = false,
              block: (MiuixMyProfileState) -> Unit): () -> Unit = {
        current(lease)?.takeIf { action in selection(it, alreadyBlocked) }?.let(block)
    }

    fun beginEdit(lease: Lease, action: Action): EditTicket? =
        current(lease)?.takeIf { action in selection(it) && action in listOf(Action.SIGNATURE, Action.AVATAR) }
            ?.let { EditTicket(lease, action, ++editGeneration) }

    /** Avatar flow has no Activity result; its one-shot callback is scoped to the original editor owner. */
    fun acceptsAvatarCompletion(ticket: EditTicket): Boolean {
        val state = readState()
        val lease = ticket.lease
        val accepted = !disposed && active && lease.fence === this &&
            ticket.action == Action.AVATAR && ticket.editGeneration == editGeneration &&
            state.target == null && (state.details == null || state.details.uid == lease.owner.uid) &&
            state.ownerKey === lease.ownerKey && lease.owner.sameSession(state.owner) &&
            lease.owner.sameSession(readOwner())
        if (accepted) editGeneration++ // Consume before invoking client code, including duplicate deliveries.
        return accepted
    }

    /** A signature editor legitimately stops its host. Accept only its exact owner and result. */
    fun acceptsResult(ticket: EditTicket, resultCode: Int, hasPayload: Boolean): Boolean {
        val state = readState()
        val lease = ticket.lease
        val accepted = !disposed && active && lease.fence === this &&
            ticket.action == Action.SIGNATURE && ticket.editGeneration == editGeneration &&
            state.ownerKey === lease.ownerKey && lease.owner.sameSession(state.owner) &&
            lease.owner.sameSession(readOwner()) && resultCode == -1 && hasPayload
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
        fun selection(state: MiuixMyProfileState, alreadyBlocked: Boolean = false): List<Action> {
            val owner = state.owner ?: return emptyList()
            val loaded = !state.loading && if (state.target == null) state.details?.uid == owner.uid
                else state.details?.let { state.target.accepts(it.uid) } == true
            if (state.target != null && !loaded) {
                return if (!state.loading) listOf(Action.REFRESH) else emptyList()
            }
            val self = loaded && owner.uid.isNotEmpty() && state.details?.uid == owner.uid
            return buildList {
                if (loaded) {
                    add(Action.AI)
                    if (state.target != null && !self) add(Action.MESSAGE)
                    if (!self || alreadyBlocked) add(Action.BLACKLIST)
                    addAll(listOf(Action.TOPICS, Action.REPLIES))
                }
                // Editing the account avatar needs a valid login, not a completed profile fetch.
                if (owner.authenticated && state.target == null && !state.loading) add(Action.AVATAR)
                addAll(listOf(Action.BROWSER, Action.COPY))
                if (!state.loading) add(Action.REFRESH)
                if (loaded && state.target == null) add(Action.SIGNATURE) // Inline, not a second Shell menu entry.
            }
        }
    }
}
