package gov.anzong.androidnga.activity.compose.drawer

import java.util.Collections
import sp.phone.profile.ProfileCacheStore

/**
 * Bounded UI snapshots for authenticated owned profiles; only explicit refresh/edit/logout/clear
 * invalidates successful data. Process-keyed login fingerprints are never persistent disk keys.
 * Synchronized because the shared manual/automatic clear coordinator also clears on a worker.
 */
internal class MiuixMyProfileCache(
    private val monotonicClock: () -> Long = { System.nanoTime() / 1_000_000L },
    private val ttlMillis: Long = 60_000L,
    private val maxEntries: Int = 8,
    private val onInvalidated: (String) -> Unit = {},
    private val readOrigin: () -> String? = { "memory-only" },
) {
    init {
        require(ttlMillis > 0L)
        require(maxEntries > 0)
    }

    internal class Lease internal constructor(
        internal val uid: String,
        internal val loginIdentity: String,
        internal val revision: Any,
        internal val epoch: Long = ProfileCacheStore.captureEpoch(),
        internal val origin: String? = null,
    ) {
        fun sameGeneration(other: Lease?) = other != null && uid == other.uid &&
            loginIdentity == other.loginIdentity && revision === other.revision && epoch == other.epoch && origin == other.origin
        override fun toString() = "MiuixMyProfileCache.Lease(redacted)"
    }
    internal data class Snapshot(val details: MiuixMyProfileDetails, val validatedAt: Long)
    private data class Key(val uid: String, val loginIdentity: String, val origin: String?)
    private class Slot(var revision: Any = Any(), var snapshot: Snapshot? = null)
    private val slots = LinkedHashMap<Key, Slot>(8, 0.75f, true)
    private var selected: Key? = null
    private var seenEpoch = ProfileCacheStore.captureEpoch()

    private fun key(owner: MiuixMyProfileOwner) = Key(owner.uid, owner.loginIdentity, readOrigin())
    private fun key(lease: Lease) = Key(lease.uid, lease.loginIdentity, lease.origin)
    private fun lease(key: Key, slot: Slot) = Lease(key.uid, key.loginIdentity, slot.revision, origin = key.origin)

    /** Logout/invalid selection retires all login generations. Disposal must not call this with null. */
    @Synchronized fun select(owner: MiuixMyProfileOwner?): Lease? {
        val epoch = ProfileCacheStore.captureEpoch()
        if (seenEpoch != epoch) { slots.clear(); selected = null; seenEpoch = epoch }
        if (owner?.authenticated != true || readOrigin() == null) {
            selected = null
            slots.clear()
            return null
        }
        val key = key(owner)
        if (selected != key) {
            // Keep a successful account snapshot, but never allow a pre-switch response to write it.
            selected?.let { slots[it]?.revision = Any() }
            selected = key
        }
        // Credential rotation for this UID permanently retires its older login snapshots.
        slots.keys.removeAll { it.uid == key.uid && it != key }
        val slot = slots.getOrPut(key) { Slot() }
        while (slots.size > maxEntries) slots.remove(slots.keys.first())
        return lease(key, slot)
    }

    /** Process account observer also evicts removed/rotated accounts while no drawer is mounted. */
    @Synchronized fun retainAccounts(owners: List<MiuixMyProfileOwner>) {
        val allowed = owners.filter { it.authenticated }.map(::key).toSet()
        slots.keys.retainAll(allowed)
        if (selected !in allowed) selected = null
    }

    @Synchronized fun isCurrent(lease: Lease?): Boolean = lease != null && lease.epoch == ProfileCacheStore.captureEpoch() && lease.origin == readOrigin() && selected == key(lease) &&
        slots[key(lease)]?.revision === lease.revision

    @Synchronized fun clearSnapshots() {
        slots.values.forEach { it.snapshot = null }
    }

    @Synchronized fun read(lease: Lease?): Snapshot? {
        if (!isCurrent(lease)) return null
        val slot = slots[key(lease!!)] ?: return null
        return slot.snapshot
    }

    /** Errors, mismatched UIDs and responses from retired requests are not cache entries. */
    @Synchronized fun store(lease: Lease?, details: MiuixMyProfileDetails?): MiuixMyProfileDetails? {
        if (!isCurrent(lease) || details == null || details.uid != lease!!.uid) return null
        val snapshot = details.copy(
            email = "暂无资料", phone = "暂无资料", ipLocation = null,
            adminForums = Collections.unmodifiableList(details.adminForums.toList()),
            reputations = Collections.unmodifiableList(details.reputations.toList()),
        )
        slots[key(lease)]?.snapshot = Snapshot(snapshot, monotonicClock())
        return snapshot
    }

    /** Invalidate before a refresh/edit starts, including edits returned while the host is stopped. */
    @Synchronized fun invalidate(lease: Lease?): Lease? {
        if (!isCurrent(lease)) return null
        val key = key(lease!!)
        val slot = slots[key] ?: return null
        slot.revision = Any()
        slot.snapshot = null
        onInvalidated(key.uid)
        return lease(key, slot)
    }
}
