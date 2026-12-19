package sp.phone.task

import sp.phone.mvp.model.entity.SubBoard

/** Local display order only. Never owns subscription state or metadata. */
object SubBoardOrderResolver {

    /** Same complete row identity as SubscriptionOperations.Key, excluding its in-memory session. */
    @JvmStatic
    fun key(board: SubBoard?): String? {
        if (board == null) return null
        return "v1:${board.type}:${board.fid}:${board.stid}:" +
            stringPart(board.tidStr) + stringPart(board.parentFidStr)
    }

    // Length prefixes keep null/empty, delimiters and arbitrary original strings distinct.
    private fun stringPart(value: String?): String =
        if (value == null) "-1:" else "${value.length}:$value"

    @JvmStatic
    fun keys(boards: List<SubBoard?>?): MutableList<String> {
        val keys = LinkedHashSet<String>()
        if (boards != null) {
            for (board in boards) {
                val key = key(board)
                if (key != null) keys.add(key)
            }
        }
        return ArrayList(keys)
    }

    /** Fresh original beans, first metadata occurrence wins; stale/duplicate keys are harmless. */
    @JvmStatic
    fun project(current: List<SubBoard?>?, saved: List<String?>?): MutableList<SubBoard> {
        val remaining = LinkedHashMap<String, SubBoard>()
        if (current != null) {
            for (board in current) {
                val key = key(board)
                if (key != null && !remaining.containsKey(key)) {
                    remaining[key] = board!!
                }
            }
        }
        val result = ArrayList<SubBoard>(remaining.size)
        if (saved != null) {
            for (key in saved) {
                val board = remaining.remove(key)
                if (board != null) result.add(board)
            }
        }
        result.addAll(remaining.values)
        return result
    }

    /** Position-only move, not swap. Caller owns notifications and the single guarded drop save. */
    @JvmStatic
    fun move(projection: MutableList<SubBoard>?, from: Int, to: Int): Boolean {
        if (projection == null || from < 0 || to < 0 || from >= projection.size ||
            to >= projection.size || from == to
        ) {
            return false
        }
        projection.add(to, projection.removeAt(from))
        return true
    }

    /** One list generation; snapshots row references/order, never copies checked state or metadata. */
    class Drag(projection: MutableList<SubBoard>?) {
        private val owner: MutableList<SubBoard>? = projection
        private val initialRows: List<SubBoard> =
            if (projection == null) ArrayList() else ArrayList(projection)
        private val initialKeys: List<String> = keys(projection)
        private var lastRows: List<SubBoard> = ArrayList(initialRows)
        private var active: Boolean = true

        fun isCurrent(projection: List<SubBoard>?): Boolean {
            if (!active || projection == null || projection !== owner || projection.size != lastRows.size) {
                return false
            }
            for (i in projection.indices) {
                if (projection[i] !== lastRows[i]) return false
            }
            return true
        }

        fun move(projection: MutableList<SubBoard>?, from: Int, to: Int): Boolean {
            if (!isCurrent(projection) || !SubBoardOrderResolver.move(projection, from, to)) {
                return false
            }
            lastRows = ArrayList(projection!!)
            return true
        }

        fun changed(projection: List<SubBoard>?): Boolean =
            isCurrent(projection) && initialKeys != keys(projection)

        fun cancel(projection: MutableList<SubBoard>?): Boolean {
            val restore = isCurrent(projection)
            active = false
            if (restore && projection != null) {
                projection.clear()
                projection.addAll(initialRows)
            }
            return restore
        }

        fun finish() {
            active = false
        }
    }
}
