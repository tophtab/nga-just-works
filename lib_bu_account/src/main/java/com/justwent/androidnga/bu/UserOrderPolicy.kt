package com.justwent.androidnga.bu

import sp.phone.common.User

/** Pure reorder semantics shared by account management and its persistence owner. */
internal object UserOrderPolicy {
    data class Move(val users: List<User>, val activeIndex: Int)

    data class Drag(
        val originalUsers: List<User>,
        val originalActiveIndex: Int,
        val sourceUserId: String,
        val users: List<User>,
        val activeIndex: Int,
    )

    /**
     * Moves one account to a new position and tracks the active account by user ID.
     * Invalid and no-op moves return null and leave both the list and selection untouched.
     */
    fun move(users: List<User>, activeIndex: Int, from: Int, to: Int): Move? {
        if (from !in users.indices || to !in users.indices || from == to) return null
        val activeUserId = users.getOrNull(activeIndex)?.userId
        val reordered = users.toMutableList().apply { add(to, removeAt(from)) }
        val newActiveIndex = activeUserId?.let { userId -> reordered.indexOfFirst { it.userId == userId } }
            ?.takeIf { it >= 0 }
            ?: activeIndex.coerceIn(0, (reordered.size - 1).coerceAtLeast(0))
        return Move(reordered, newActiveIndex)
    }

    fun beginDrag(users: List<User>, activeIndex: Int, sourceUserId: String): Drag? {
        if (users.isEmpty() || activeIndex !in users.indices || users.none { it.userId == sourceUserId }) {
            return null
        }
        return Drag(
            originalUsers = users,
            originalActiveIndex = activeIndex,
            sourceUserId = sourceUserId,
            users = users,
            activeIndex = activeIndex,
        )
    }

    fun moveDuringDrag(drag: Drag, targetUserId: String): Drag {
        val from = drag.users.indexOfFirst { it.userId == drag.sourceUserId }
        val to = drag.users.indexOfFirst { it.userId == targetUserId }
        if (from !in drag.users.indices || to !in drag.users.indices || from == to) return drag
        val activeUserId = drag.users.getOrNull(drag.activeIndex)?.userId
        val reordered = drag.users.toMutableList().apply { add(to, removeAt(from)) }
        val activeIndex = activeUserId?.let { userId -> reordered.indexOfFirst { it.userId == userId } }
            ?.takeIf { it >= 0 }
            ?: drag.activeIndex.coerceIn(0, (reordered.size - 1).coerceAtLeast(0))
        return drag.copy(users = reordered, activeIndex = activeIndex)
    }

    fun finishDrag(drag: Drag): Move? {
        if (drag.users.map { it.userId } == drag.originalUsers.map { it.userId }) return null
        return Move(drag.users, drag.activeIndex)
    }

    fun cancelDrag(drag: Drag): Move = Move(drag.originalUsers, drag.originalActiveIndex)
}
