package sp.phone.ui.fragment.dialog

/** Shared input rules; Android UI, navigation and network operations remain in their owners. */
object InputDialogPolicy {

    /** Preserve the existing UTF-16 length check rather than imposing a new encoding/trim rule. */
    @JvmStatic
    fun isCommentLengthValid(value: CharSequence?): Boolean {
        val length = value?.length ?: 0
        return length in 6..650
    }

    /** Numeric text must obey the old picker bounds; incomplete drafts are never silently clamped. */
    @JvmStatic
    fun parseJump(draft: CharSequence?, minimum: Int, maximum: Int): Int? {
        if (draft == null || minimum > maximum) return null
        val value = draft.toString().trim { it <= ' ' }
        if (value.isEmpty()) return null
        for (i in value.indices) {
            val c = value[i]
            if (c < '0' || c > '9') return null
        }
        return try {
            val parsed = value.toInt()
            if (parsed in minimum..maximum) parsed else null
        } catch (_: NumberFormatException) {
            null
        }
    }
}
