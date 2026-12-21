package sp.phone.vote

import android.content.Context
import android.content.SharedPreferences
import gov.anzong.androidnga.base.util.ContextUtils

interface VoteChoiceStorage {
    fun get(key: String): Int?
    fun put(key: String, choice: Int)
}

class SharedPrefsVoteChoiceStorage(
    private val prefsProvider: () -> SharedPreferences? = {
        runCatching { ContextUtils.getContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }.getOrNull()
    },
    private val fallbackPrefsProvider: () -> SharedPreferences? = {
        runCatching { ContextUtils.getContext().getSharedPreferences(MIGRATED_PREFS_NAME, Context.MODE_PRIVATE) }.getOrNull()
    },
) : VoteChoiceStorage {
    override fun get(key: String): Int? {
        val prefs = prefsProvider()
        if (prefs != null && prefs.contains(key)) {
            return runCatching { prefs.getInt(key, 0) }.getOrNull()?.takeIf { it in -1..1 }
        }
        val fallback = fallbackPrefsProvider() ?: return null
        if (!fallback.contains(key)) return null
        return runCatching { fallback.getInt(key, 0) }.getOrNull()?.takeIf { it in -1..1 }
    }

    override fun put(key: String, choice: Int) {
        val prefs = prefsProvider() ?: return
        prefs.edit().putInt(key, choice.coerceIn(-1, 1)).apply()
    }

    companion object {
        private const val PREFS_NAME = "post-vote-v1"
        private const val MIGRATED_PREFS_NAME = "post_vote_choices"
    }
}

class InMemoryVoteChoiceStorage : VoteChoiceStorage {
    private val map = mutableMapOf<String, Int>()
    override fun get(key: String): Int? = map[key]
    override fun put(key: String, choice: Int) { map[key] = choice.coerceIn(-1, 1) }
}

/**
 * Account-scoped post vote state with optimistic transitions and server-delta reconciliation.
 * Choice values: -1 (downvote), 0 (none), +1 (upvote).
 */
class PostVoteStore(
    private val storage: VoteChoiceStorage = SharedPrefsVoteChoiceStorage(),
) {
    data class Key(val owner: String, val tid: Int, val pid: Int) {
        val storageKey: String get() = "$owner:$tid:$pid"
    }

    data class PendingRequest(
        val key: Key,
        val command: Int,
        val beforeChoice: Int,
        val optimisticChoice: Int,
        val optimisticScoreDelta: Int,
        val epoch: Long,
    )

    data class Reconciled(
        val success: Boolean,
        val finalChoice: Int,
        val scoreDeltaFromBefore: Int,
    )

    private val memory = mutableMapOf<String, Int>()
    private val pending = mutableMapOf<Key, PendingRequest>()
    private var activeOwner: String = ""
    private var epoch: Long = 0L

    @Synchronized
    fun setAccountOwner(owner: String?) {
        val normalized = owner?.trim().orEmpty()
        if (normalized == activeOwner) return
        activeOwner = normalized
        epoch++
        pending.clear()
    }

    @Synchronized
    fun choice(tid: Int, pid: Int): Int {
        val key = makeKey(tid, pid) ?: return 0
        pending[key]?.takeIf { it.epoch == epoch }?.let { return it.optimisticChoice }
        memory[key.storageKey]?.let { return it }
        val loaded = storage.get(key.storageKey)?.takeIf { it in -1..1 } ?: 0
        memory[key.storageKey] = loaded
        return loaded
    }

    @Synchronized
    fun begin(tid: Int, pid: Int, isUpvote: Boolean): PendingRequest? {
        val key = makeKey(tid, pid) ?: return null
        if (pending.containsKey(key)) return null
        val command = if (isUpvote) 1 else -1
        val before = choice(tid, pid)
        val optimistic = if (before == command) 0 else command
        val req = PendingRequest(
            key = key,
            command = command,
            beforeChoice = before,
            optimisticChoice = optimistic,
            optimisticScoreDelta = optimistic - before,
            epoch = epoch,
        )
        pending[key] = req
        return req
    }

    /** Returns null if the request is stale (account switched or duplicate). */
    @Synchronized
    fun complete(request: PendingRequest, serverDelta: Int?): Reconciled? {
        if (pending[request.key] !== request) return null
        pending.remove(request.key)
        if (request.epoch != epoch) return null
        if (!isValidDelta(request.command, serverDelta)) {
            return Reconciled(success = false, finalChoice = request.beforeChoice, scoreDeltaFromBefore = 0)
        }
        val delta = serverDelta!!
        val finalChoice = if (delta * request.command > 0) request.command else 0
        memory[request.key.storageKey] = finalChoice
        runCatching { storage.put(request.key.storageKey, finalChoice) }
        return Reconciled(success = true, finalChoice = finalChoice, scoreDeltaFromBefore = delta)
    }

    private fun makeKey(tid: Int, pid: Int): Key? {
        val owner = activeOwner.ifEmpty { ANONYMOUS_OWNER }
        if (tid <= 0 || pid < 0) return null
        return Key(owner, tid, pid)
    }

    companion object {
        private const val ANONYMOUS_OWNER = "guest"
        val shared: PostVoteStore by lazy { PostVoteStore() }

        fun isValidDelta(command: Int, delta: Int?): Boolean {
            if (delta == null) return false
            return when (command) {
                1 -> delta == 1 || delta == 2 || delta == -1
                -1 -> delta == -1 || delta == -2 || delta == 1
                else -> false
            }
        }
    }
}
