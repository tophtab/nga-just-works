package sp.phone.vote

import java.util.Objects

/** Account-scoped, choice-only vote state. No Android, list positions or credentials in storage keys. */
class PostVoteRepository(private val store: Store) {
    interface Store {
        fun get(key: String): Int?
        fun put(key: String, choice: Int)
    }

    class Account(
        @JvmField val owner: String,
        internal val cookie: String,
    ) {
        internal fun same(other: Account?): Boolean =
            other != null && owner == other.owner && cookie == other.cookie

        override fun toString(): String = "VoteAccount(redacted)"
    }

    class Key private constructor(
        @JvmField val owner: String,
        @JvmField val tid: Int,
        @JvmField val pid: Int,
    ) {
        fun storageKey(): String = "$owner:$tid:$pid"

        override fun equals(other: Any?): Boolean {
            if (other !is Key) return false
            return tid == other.tid && pid == other.pid && owner == other.owner
        }

        override fun hashCode(): Int = Objects.hash(owner, tid, pid)

        companion object {
            private val OWNER_REGEX = Regex("[1-9][0-9]{0,9}")

            @JvmStatic
            fun create(owner: String?, tid: Int, pid: Int, floorKnown: Boolean, floor: Int): Key? {
                if (owner == null || !OWNER_REGEX.matches(owner) || owner.toLong() > Int.MAX_VALUE
                    || tid <= 0 || pid < 0 || !floorKnown || floor < 0 || (pid == 0 && floor != 0)
                ) {
                    return null
                }
                return Key(owner, tid, pid)
            }
        }
    }

    class Request internal constructor(
        @JvmField val key: Key,
        @JvmField val command: Int,
        @JvmField val beforeChoice: Int,
        internal val account: Account,
        internal val epoch: Long,
    ) {
        @JvmField
        val optimisticChoice: Int = if (beforeChoice == command) 0 else command

        fun cookieHeader(): String = account.cookie

        override fun toString(): String = "VoteRequest(redacted)"
    }

    class Result internal constructor(
        @JvmField val success: Boolean,
        @JvmField val choice: Int,
        @JvmField val scoreDelta: Int,
    )

    private val pending = HashMap<Key, Request>()
    private var account: Account? = null
    private var epoch: Long = 0

    @Synchronized
    fun setAccount(next: Account?) {
        val currentAccount = account
        if (if (currentAccount == null) next == null else currentAccount.same(next)) return
        epoch++
        account = next
    }

    @Synchronized
    fun invalidateAccount() {
        epoch++
        account = null
    }

    @Synchronized
    fun savedChoice(key: Key?): Int? {
        val value = key?.let { store.get(it.storageKey()) }
        return if (value != null && value in -1..1) value else null
    }

    @Synchronized
    fun choice(key: Key?): Int {
        if (!owns(key)) return 0
        val request = pending[key]
        if (request != null && current(request)) return request.optimisticChoice
        return savedChoice(key) ?: 0
    }

    @Synchronized
    fun begin(key: Key?, command: Int): Request? {
        val activeAccount = account ?: return null
        if (!owns(key) || (command != 1 && command != -1) || pending.containsKey(key)) return null
        val nonNullKey = key!!
        val request = Request(nonNullKey, command, choice(nonNullKey), activeAccount, epoch)
        pending[nonNullKey] = request
        return request
    }

    /** A null result means stale/duplicate: no cache, score, toast or UI side effect is authorized. */
    @Synchronized
    fun complete(request: Request?, delta: Int?): Result? {
        if (request == null || pending[request.key] !== request) return null
        pending.remove(request.key)
        if (!current(request)) return null
        if (!validDelta(request.command, delta)) return Result(false, request.beforeChoice, 0)
        val nonNullDelta = delta!!
        val choice = if (nonNullDelta * request.command > 0) request.command else 0
        // Persist explicit NONE as well: a confirmed cancellation is not an unknown choice.
        try {
            store.put(request.key.storageKey(), choice)
        } catch (_: RuntimeException) {
            // A synchronous persistence failure must still finish/roll back the local transaction.
            return Result(false, request.beforeChoice, 0)
        }
        return Result(true, choice, nonNullDelta)
    }

    private fun owns(key: Key?): Boolean = account != null && key != null && account!!.owner == key.owner

    private fun current(request: Request): Boolean =
        epoch == request.epoch && account != null && account!!.same(request.account)

    companion object {
        @JvmStatic
        fun validDelta(command: Int, delta: Int?): Boolean =
            delta != null && (command == 1 || command == -1) &&
                (delta == command || delta == 2 * command || delta == -command)
    }
}
