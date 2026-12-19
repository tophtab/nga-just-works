package sp.phone.common

/** Request-local classic profile identity; never saved, displayed, or logged with credentials. */
class ProfileActionOwner private constructor(user: User?) {
    private val uid: String? = user?.userId
    private val session: String? = user?.cid

    fun sameSession(current: User?): Boolean =
        uid == current?.userId && session == current?.cid

    override fun toString(): String = "ProfileActionOwner(redacted)"

    companion object {
        @JvmStatic
        fun capture(user: User?): ProfileActionOwner = ProfileActionOwner(user)
    }
}
