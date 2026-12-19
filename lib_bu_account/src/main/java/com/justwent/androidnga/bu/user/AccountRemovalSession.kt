package com.justwent.androidnga.bu.user

/** One transient delete intent. Resolve against the current account/session, never a saved index. */
class AccountRemovalSession(
    val userId: String,
    private val sessionId: String?,
    val nickname: String,
) {
    var isOpen: Boolean = true
        private set

    /** Consumed before returning an index, so a repeated/late callback cannot delete twice. */
    fun confirm(currentUserIds: List<String?>, currentSessionIds: List<String?>): Int {
        if (!isOpen) return -1
        isOpen = false
        if (currentUserIds.size != currentSessionIds.size) return -1
        for (index in currentUserIds.indices) {
            if (userId == currentUserIds[index] && sessionId == currentSessionIds[index]) {
                return index
            }
        }
        return -1
    }

    fun cancel(): Boolean {
        if (!isOpen) return false
        isOpen = false
        return true
    }
}
