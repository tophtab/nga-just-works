package gov.anzong.androidnga.activity.compose.board

import gov.anzong.androidnga.core.board.data.BoardEntity
import java.util.UUID

internal data class BookmarkGroup(val id: String, val name: String)

/** One global list for every appearance. Unassigned boards always belong to the first group. */
internal data class BookmarkGroups(
    val items: List<BookmarkGroup> = listOf(BookmarkGroup("default", "我的收藏")),
    val assignments: Map<String, String> = emptyMap(),
) {
    val firstId: String get() = items.first().id
    fun groupOf(key: String): String = assignments[key] ?: firstId

    fun accepts(name: String, except: String? = null): Boolean {
        val label = name.trim()
        return label.isNotEmpty() && label.none { it.isISOControl() } &&
            items.none { it.id != except && it.name.equals(label, ignoreCase = true) }
    }

    fun create(name: String): BookmarkGroups? {
        if (!accepts(name)) return null
        return copy(items = items + BookmarkGroup(UUID.randomUUID().toString(), name.trim()))
    }

    fun rename(id: String, name: String): BookmarkGroups? {
        if (!accepts(name, id) || items.none { it.id == id }) return null
        return copy(items = items.map { if (it.id == id) it.copy(name = name.trim()) else it })
    }

    fun delete(id: String): BookmarkGroups? {
        if (items.size == 1 || items.none { it.id == id }) return null
        val remaining = items.filterNot { it.id == id }
        return BookmarkGroups(remaining, assignments.filterValues { it != id && it != remaining.first().id })
    }

    fun assign(key: String, id: String): BookmarkGroups {
        require(items.any { it.id == id })
        return copy(assignments = if (id == firstId) assignments - key else assignments + (key to id))
    }

    fun retain(boards: List<BoardEntity>): BookmarkGroups {
        if (assignments.isEmpty()) return this
        val keys = boards.mapTo(hashSetOf(), ::bookmarkStableKey)
        return copy(assignments = assignments.filterKeys { it in keys })
    }

    fun visible(boards: List<BoardEntity>, groupId: String?): List<BoardEntity> =
        if (groupId == null) boards else boards.filter { groupOf(bookmarkStableKey(it)) == groupId }

    /** Reordering the visible subset must leave hidden groups' slots untouched. */
    fun move(boards: MutableList<BoardEntity>, groupId: String?, from: Int, to: Int): Boolean {
        if (groupId == null) return BookmarkOrder.move(boards, from, to)
        val slots = boards.indices.filter { groupOf(bookmarkStableKey(boards[it])) == groupId }
        val visible = slots.mapTo(mutableListOf()) { boards[it] }
        if (!BookmarkOrder.move(visible, from, to)) return false
        slots.forEachIndexed { i, slot -> boards[slot] = visible[i] }
        return true
    }
}

internal enum class BookmarkSource { MISSING, READABLE, UNREADABLE }

internal data class BookmarkData(
    val source: BookmarkSource,
    val boards: List<BoardEntity> = emptyList(),
    val groups: BookmarkGroups = BookmarkGroups(),
)
