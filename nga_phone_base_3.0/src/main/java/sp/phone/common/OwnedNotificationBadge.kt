package sp.phone.common

/**
 * One selected account's in-memory unread reply badge. No preferences, cookie persistence,
 * polling or Android dependencies. All callers are confined to NotificationController's main thread.
 */
class OwnedNotificationBadge {
    private var uid: String? = null
    private var cookie: String? = null
    private var generation: Long = 0
    private var count: Int = 0
    private var pending: Request? = null

    /** Immutable request credentials and ownership epoch; never print the Cookie. */
    class Request internal constructor(
        internal val source: OwnedNotificationBadge,
        internal val generation: Long,
        internal val uid: String,
        private val cookie: String,
    ) {
        fun cookie(): String = cookie

        override fun toString(): String = "NotificationRequest(redacted)"
    }

    fun select(uid: String?, cookie: String?) {
        var normalizedUid = uid
        var normalizedCookie = cookie
        if (normalizedUid.isNullOrEmpty() || normalizedCookie.isNullOrEmpty()) {
            normalizedUid = null
            normalizedCookie = null
        }
        if (this.uid == normalizedUid && this.cookie == normalizedCookie) return
        this.uid = normalizedUid
        this.cookie = normalizedCookie
        clear()
    }

    fun begin(): Request? {
        val currentUid = uid ?: return null
        val currentCookie = cookie ?: return null
        val request = Request(this, generation, currentUid, currentCookie)
        pending = request
        return request
    }

    private fun finish(request: Request?): Boolean {
        if (request == null || request.source !== this || request !== pending ||
            request.generation != generation || request.uid != uid
        ) {
            return false
        }
        pending = null
        return true
    }

    fun success(request: Request?, count: Int): Boolean {
        if (!finish(request)) return false
        this.count = maxOf(0, count)
        return true
    }

    /** A transport failure is terminal, but does not erase an already known count. */
    fun error(request: Request?): Boolean = finish(request)

    /** Inbox entry only clears local UI state and revokes old requests; never marks server messages read. */
    fun clear() {
        generation++
        pending = null
        count = 0
    }

    fun count(): Int = count

    override fun toString(): String = "OwnedNotificationBadge(redacted)"
}
