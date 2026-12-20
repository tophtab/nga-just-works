package sp.phone.view.editor

/** A view-local scan cache; uncertain edits always use the unchanged full parser. */
class InlineMediaScan {
    private var tokens: List<InlineMediaSource.Token> = emptyList()
    private var attachmentsPrefix: String? = null
    private var sourceOwner: CharSequence? = null
    private var sourceLength: Int = -1
    private var fullRequired: Boolean = true
    private val boundaries = ArrayList<Boundary>()
    private var pending: Edit? = null

    fun beforeChange(source: CharSequence, start: Int, removed: Int, added: Int) {
        if (fullRequired || pending != null || source !== sourceOwner || source.length != sourceLength ||
            start < 0 || start > sourceLength || removed < 0 || added < 0 ||
            removed + added != 1 || start + removed > sourceLength ||
            (removed == 1 && structural(source[start])) || !plainAt(start)
        ) {
            invalidate()
            return
        }
        pending = Edit(start, removed, added)
    }

    fun changed(source: CharSequence, start: Int, removed: Int, added: Int) {
        val current = pending
        if (current == null || current.confirmed || source !== sourceOwner ||
            start != current.start || removed != current.removed ||
            added != current.added || source.length != sourceLength + added - removed ||
            (added == 1 && structural(source[start]))
        ) {
            invalidate()
            return
        }
        current.confirmed = true
    }

    fun scan(source: CharSequence, prefix: String?): List<InlineMediaSource.Token> {
        val current = pending
        val expectedLength = sourceLength + (if (current == null) 0 else current.added - current.removed)
        if (fullRequired || source !== sourceOwner || attachmentsPrefix != prefix ||
            source.length != expectedLength || (current != null && !current.confirmed)
        ) {
            val snapshot = source.toString()
            tokens = InlineMediaSource.parse(snapshot, prefix)
            boundaries.clear()
            for (i in snapshot.indices) {
                val c = snapshot[i]
                if (c == '[' || c == ']') {
                    // Unlike emoticons, image contents start after the opening ']'.
                    // Reject even unknown/invalid or multiline images, not just parsed tokens.
                    val plainAfter = c == ']' && !snapshot.regionMatches(i - 4, "[img]", 0, 5, ignoreCase = true)
                    boundaries.add(Boundary(i, plainAfter))
                }
            }
            attachmentsPrefix = prefix
            sourceOwner = source
            fullRequired = false
        } else if (current != null) {
            val delta = current.added - current.removed
            val shifted = ArrayList<InlineMediaSource.Token>(tokens.size)
            for (token in tokens) {
                shifted.add(
                    if (token.start < current.start) {
                        token
                    } else {
                        InlineMediaSource.Token(
                            token.start + delta,
                            token.end + delta,
                            token.source,
                            token.resource,
                            token.image,
                        )
                    },
                )
            }
            tokens = shifted
            for (boundary in boundaries) {
                if (boundary.offset >= current.start) boundary.offset += delta
            }
        }
        sourceLength = source.length
        pending = null
        return tokens
    }

    fun invalidate() {
        fullRequired = true
        sourceOwner = null
        tokens = emptyList()
        boundaries.clear()
        pending = null
    }

    /** A match cannot cross '[' or ']', except the ']' in its exact image opener. */
    private fun plainAt(position: Int): Boolean {
        var low = 0
        var high = boundaries.size
        while (low < high) {
            val middle = (low + high) ushr 1
            if (boundaries[middle].offset < position) low = middle + 1
            else high = middle
        }
        return low == 0 || boundaries[low - 1].plainAfter
    }

    private class Boundary(var offset: Int, val plainAfter: Boolean)

    private class Edit(val start: Int, val removed: Int, val added: Int) {
        var confirmed: Boolean = false
    }

    companion object {
        private fun structural(c: Char): Boolean {
            return c == '[' || c == ']' || c == '\n' || c == '\r'
        }
    }
}
