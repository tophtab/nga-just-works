package gov.anzong.androidnga.activity.compose.drawer

/** Identifies requested profile data, never viewer credentials. */
internal data class MiuixMyProfileTarget(val query: String, val uid: String?, val username: String?) {
    // ProfileActivity has already applied its UID alias and legacy GBK username encoding.
    private val explicitUid: String? = query.takeIf { it.startsWith("uid=") }?.removePrefix("uid=")

    fun queryFor(resolvedUid: String?): String = resolvedUid?.let { "uid=$it" } ?: query

    fun accepts(responseUid: String, resolvedUid: String? = null): Boolean =
        responseUid.toIntOrNull()?.let { it != 0 } == true &&
            (explicitUid == null || responseUid == explicitUid) &&
            (resolvedUid == null || responseUid == resolvedUid)
}
