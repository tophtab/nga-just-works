package sp.phone.common

/** Shared UID-only policy. Display names and route labels never grant self permissions. */
object BlacklistPolicy {
    private val UID_REGEX = Regex("[1-9][0-9]*")

    @JvmStatic
    fun isSelf(targetUid: String?, currentUid: String?): Boolean =
        !targetUid.isNullOrEmpty() && targetUid == currentUid

    @JvmStatic
    fun canAdd(targetUid: String?, currentUid: String?): Boolean =
        targetUid != null && UID_REGEX.matches(targetUid) && !isSelf(targetUid, currentUid)

    /** A legacy self entry is removable only on an explicit user action. */
    @JvmStatic
    fun canToggle(targetUid: String?, currentUid: String?, alreadyBlocked: Boolean): Boolean =
        alreadyBlocked || canAdd(targetUid, currentUid)
}
