package sp.phone.profile

import java.util.Comparator
import java.util.Objects

/** Disposable observations and failure metadata; all access is confined to the repository owner. */
class AuthorLocationCache {

    enum class Kind {
        OBSERVATION,
        FAILURE,
        NETWORK_FAILURE,
        RATE_LIMIT,
    }

    class Key(
        @JvmField val origin: String,
        @JvmField val account: String,
        @JvmField val author: Int,
    ) {
        constructor(session: ProfileSession, author: Int) : this(
            session.origin,
            session.accountUid,
            author,
        )

        override fun equals(other: Any?): Boolean {
            if (other !is Key) {
                return false
            }
            return author == other.author && origin == other.origin && account == other.account
        }

        override fun hashCode(): Int = Objects.hash(origin, account, author)
    }

    class Entry(
        @JvmField val key: Key,
        @JvmField val kind: Kind,
        @JvmField val location: String?,
        @JvmField val observedAt: Long,
        @JvmField val expiresAt: Long,
    ) {
        fun isFresh(now: Long): Boolean = observedAt <= now && now < expiresAt
    }

    private val entries = LinkedHashMap<Key, Entry>()

    fun restore(stored: List<Entry>, now: Long) {
        entries.clear()
        val sorted = ArrayList(stored)
        sorted.sortWith(Comparator.comparingLong { it.observedAt })
        for (entry in sorted) {
            if (entry.isFresh(now)) {
                put(entry)
            }
        }
    }

    fun get(key: Key, now: Long): Entry? {
        val entry = entries[key]
        if (entry != null && !entry.isFresh(now)) {
            entries.remove(key)
            return null
        }
        return entry
    }

    fun isPaused(session: ProfileSession, now: Long): Boolean =
        get(Key(session, 0), now) != null

    fun observe(key: Key, location: String?, now: Long) {
        put(Entry(key, Kind.OBSERVATION, location, now, addTime(now, FRESH_MILLIS)))
    }

    fun fail(key: Key, now: Long) {
        put(Entry(key, Kind.FAILURE, null, now, addTime(now, FAILURE_MILLIS)))
    }

    fun failNetwork(key: Key, now: Long) {
        put(Entry(key, Kind.NETWORK_FAILURE, null, now, addTime(now, NETWORK_FAILURE_MILLIS)))
    }

    fun pause(session: ProfileSession, now: Long, retryAt: Long) {
        put(
            Entry(
                Key(session, 0),
                Kind.RATE_LIMIT,
                null,
                now,
                maxOf(addTime(now, RATE_LIMIT_MILLIS), retryAt),
            ),
        )
    }

    fun snapshot(): List<Entry> = ArrayList(entries.values)

    private fun put(entry: Entry) {
        entries.remove(entry.key)
        entries[entry.key] = entry
        while (entries.size > MAX_ENTRIES) {
            var oldest = entries.keys.iterator().next()
            for (candidate in entries.values) {
                if (candidate.kind != Kind.RATE_LIMIT) {
                    oldest = candidate.key
                    break
                }
            }
            // Observation churn in another account must not shorten an active server pause.
            entries.remove(oldest)
        }
    }

    companion object {
        const val FRESH_MILLIS: Long = 24 * 60 * 60 * 1000L
        const val NETWORK_FAILURE_MILLIS: Long = 30_000L
        const val FAILURE_MILLIS: Long = 10 * 60 * 1000L
        const val RATE_LIMIT_MILLIS: Long = 30 * 60 * 1000L
        const val MAX_ENTRIES: Int = 1000

        @JvmStatic
        fun addTime(start: Long, duration: Long): Long =
            if (duration > Long.MAX_VALUE - start) Long.MAX_VALUE else start + duration
    }
}
