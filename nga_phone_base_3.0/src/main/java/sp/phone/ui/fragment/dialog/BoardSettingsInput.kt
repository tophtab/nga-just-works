package sp.phone.ui.fragment.dialog

/** Validation shared by the classic and Miuix add-board forms. */
object BoardSettingsInput {
    data class Value(val name: String, val fid: Int, val stid: Int)

    @JvmStatic
    fun parse(name: String, fid: String, stid: String): Value? {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return null
        val cleanFid = parseOptionalId(fid) ?: return null
        val cleanStid = parseOptionalId(stid) ?: return null
        if (cleanFid == 0 && cleanStid == 0) return null
        return Value(cleanName, cleanFid, cleanStid)
    }

    private fun parseOptionalId(raw: String): Int? {
        val value = raw.trim()
        if (value.isEmpty()) return 0
        return value.toIntOrNull()
    }
}
