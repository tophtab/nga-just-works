package sp.phone.ui.fragment.dialog

import java.util.Locale

/** Parse once, then navigate through the existing TopicList/ArticleList URI contracts. */
object BoardUrlInput {
    enum class Destination { BOARD, TOPIC }
    data class Target(val destination: Destination, val path: String)

    private val location = Regex("""(?i)(?:^|/)(thread|read)\.php\?([^\s\[\]<>#"'()]*)""")
    private val signedId = Regex("[+-]?[0-9]+")
    private val positiveId = Regex("[0-9]+")

    @JvmStatic
    fun parse(raw: String): Target? {
        val match = location.find(raw.trim()) ?: return null
        val board = match.groupValues[1].equals("thread", ignoreCase = true)
        val keys = if (board) setOf("fid", "stid") else setOf("tid", "pid")
        val parameters = linkedMapOf<String, Int>()
        val query = match.groupValues[2].replace("&amp;", "&", ignoreCase = true)
        for (part in query.split('&')) {
            val pair = part.split('=', limit = 2)
            val key = pair[0].lowercase(Locale.US)
            if (key !in keys) continue
            if (pair.size != 2) return null
            val value = pair[1]
            if (!(if (board) signedId else positiveId).matches(value)) return null
            val id = value.toIntOrNull() ?: return null
            if (!board && id <= 0) return null
            if (parameters.containsKey(key) && parameters[key] != id) return null
            parameters[key] = id
        }
        if (board) {
            // The previous URL flow chose a collection before an ordinary board.
            val stid = parameters["stid"] ?: 0
            val fid = parameters["fid"] ?: 0
            val queryId = when {
                stid != 0 -> "stid=$stid"
                fid != 0 -> "fid=$fid"
                else -> return null
            }
            return Target(Destination.BOARD, "thread.php?$queryId")
        }
        // pid-first ordering is the established reply-location URI contract.
        val queryIds = listOf("pid", "tid").mapNotNull { key -> parameters[key]?.let { "$key=$it" } }
        if (queryIds.isEmpty()) return null
        return Target(Destination.TOPIC, "read.php?${queryIds.joinToString("&")}")
    }
}
