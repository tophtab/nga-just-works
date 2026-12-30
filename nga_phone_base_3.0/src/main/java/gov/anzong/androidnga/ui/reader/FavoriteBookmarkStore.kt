package gov.anzong.androidnga.ui.reader

import gov.anzong.androidnga.common.util.suspendRunCatching
import kotlinx.coroutines.CompletableDeferred

/**
 * Process-scoped in-memory cache for per-account favorites indexes.
 * Stores only account owner IDs and normalized origins — never [sp.phone.mvp.model.thread.ArticleAccount] or cookies.
 */
class FavoriteBookmarkStore(
    private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
    private val ttlMs: Long = DEFAULT_TTL_MS,
) {
    data class Key(val owner: String, val origin: String)

    private data class Entry(
        val index: Map<Int, Map<Int, Int>>,
        val loadedAtMs: Long,
        val pagesDirty: Boolean = false,
    )

    private class InFlight(
        val deferred: CompletableDeferred<Map<Int, Map<Int, Int>>>,
        val epoch: Long,
    )

    private val lock = Any()
    private val entries = mutableMapOf<Key, Entry>()
    private val inFlight = mutableMapOf<Key, InFlight>()
    private val ownerEpochs = mutableMapOf<String, Long>()

    suspend fun getOrLoad(
        key: Key,
        forceRefresh: Boolean = false,
        shouldCommit: () -> Boolean = { true },
        loader: suspend () -> Map<Int, Map<Int, Int>>,
    ): Map<Int, Map<Int, Int>> {
        val (leader, active) = synchronized(lock) {
            val now = clock()
            val cached = entries[key]
            if (!forceRefresh && cached != null && now - cached.loadedAtMs < ttlMs) {
                return cached.index
            }
            val epoch = ownerEpochs[key.owner] ?: 0L
            val existing = inFlight[key]
            if (existing != null && existing.epoch == epoch) {
                false to existing
            } else {
                val created = InFlight(CompletableDeferred(), epoch)
                inFlight[key] = created
                true to created
            }
        }
        if (!leader) return active.deferred.await()
        try {
            val result = suspendRunCatching { loader() }
            synchronized(lock) {
                if (inFlight[key] === active) inFlight.remove(key)
                result.onSuccess { loaded ->
                    val currentEpoch = ownerEpochs[key.owner] ?: 0L
                    if (currentEpoch == active.epoch && shouldCommit()) {
                        entries[key] = Entry(index = loaded, loadedAtMs = clock(), pagesDirty = false)
                    }
                }
            }
            return result.fold(
                onSuccess = { loaded ->
                    active.deferred.complete(loaded)
                    loaded
                },
                onFailure = { error ->
                    active.deferred.completeExceptionally(error)
                    throw error
                },
            )
        } finally {
            if (!active.deferred.isCompleted) {
                synchronized(lock) {
                    if (inFlight[key] === active) inFlight.remove(key)
                }
                active.deferred.cancel()
            }
        }
    }

    fun applyMutation(key: Key, tid: Int, pid: Int, added: Boolean) {
        synchronized(lock) {
            ownerEpochs[key.owner] = (ownerEpochs[key.owner] ?: 0L) + 1L
            val cached = entries[key] ?: return
            if (clock() - cached.loadedAtMs >= ttlMs) {
                entries.remove(key)
                return
            }
            val updated = cached.index.toMutableMap()
            val threadPages = updated[tid].orEmpty()
            val nextThreadPages = if (added) threadPages + (pid to 1) else threadPages - pid
            if (nextThreadPages.isEmpty()) updated.remove(tid) else updated[tid] = nextThreadPages
            entries[key] = cached.copy(index = updated, pagesDirty = true)
        }
    }

    fun arePagesDirty(key: Key): Boolean = synchronized(lock) {
        val cached = entries[key] ?: return false
        clock() - cached.loadedAtMs < ttlMs && cached.pagesDirty
    }

    fun invalidate(owner: String?) {
        val normalized = owner?.trim().orEmpty()
        if (normalized.isEmpty() || normalized == "guest") return
        synchronized(lock) {
            ownerEpochs[normalized] = (ownerEpochs[normalized] ?: 0L) + 1L
            entries.keys.removeAll { it.owner == normalized }
        }
    }

    fun clear() {
        synchronized(lock) {
            entries.clear()
            inFlight.clear()
            ownerEpochs.clear()
        }
    }

    companion object {
        const val DEFAULT_TTL_MS = 120_000L
        val shared: FavoriteBookmarkStore by lazy { FavoriteBookmarkStore() }

        fun normalizeOrigin(origin: String): String = origin.trim().trimEnd('/').lowercase()
    }
}
