package gov.anzong.androidnga.activity.compose.filter

/**
 * Immutable, zero-dependency Aho-Corasick multi-pattern matcher packed into primitive CSR arrays.
 * [containsAny] performs single-pass O(L) scanning with immediate short-circuit and zero object
 * allocation (including for CJK/Unicode characters).
 */
class AhoCorasickMatcher private constructor(
    private val edgeStart: IntArray,
    private val edgeChars: CharArray,
    private val edgeTargets: IntArray,
    private val fail: IntArray,
    private val isTerminal: BooleanArray,
) {

    fun containsAny(text: CharSequence): Boolean {
        var state = 0
        val length = text.length
        for (i in 0 until length) {
            val ch = text[i]
            var next = transition(state, ch)
            while (next < 0 && state != 0) {
                state = fail[state]
                next = transition(state, ch)
            }
            state = if (next >= 0) next else 0
            if (isTerminal[state]) {
                return true
            }
        }
        return false
    }

    private fun transition(state: Int, ch: Char): Int {
        val start = edgeStart[state]
        val end = edgeStart[state + 1]
        val count = end - start
        if (count == 0) return -1
        if (count <= LINEAR_SCAN_THRESHOLD) {
            for (idx in start until end) {
                val edgeChar = edgeChars[idx]
                if (edgeChar == ch) return edgeTargets[idx]
                if (edgeChar > ch) return -1
            }
            return -1
        }
        var lo = start
        var hi = end - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val edgeChar = edgeChars[mid]
            when {
                edgeChar < ch -> lo = mid + 1
                edgeChar > ch -> hi = mid - 1
                else -> return edgeTargets[mid]
            }
        }
        return -1
    }

    companion object {
        private const val LINEAR_SCAN_THRESHOLD = 8

        fun build(patterns: Collection<String>): AhoCorasickMatcher? {
            val children = ArrayList<HashMap<Char, Int>>()
            val terminal = ArrayList<Boolean>()
            children.add(HashMap())
            terminal.add(false)

            var hasPattern = false
            for (pattern in patterns) {
                if (pattern.isEmpty()) continue
                hasPattern = true
                var state = 0
                for (i in 0 until pattern.length) {
                    val ch = pattern[i]
                    val edges = children[state]
                    var next = edges[ch]
                    if (next == null) {
                        next = children.size
                        edges[ch] = next
                        children.add(HashMap())
                        terminal.add(false)
                    }
                    state = next
                }
                terminal[state] = true
            }
            if (!hasPattern) return null

            val nodeCount = children.size
            val fail = IntArray(nodeCount)
            val isTerminal = BooleanArray(nodeCount) { terminal[it] }
            val queue = IntArray(nodeCount)
            var head = 0
            var tail = 0

            for ((_, child) in children[0]) {
                fail[child] = 0
                queue[tail++] = child
            }

            while (head < tail) {
                val current = queue[head++]
                for ((ch, next) in children[current]) {
                    queue[tail++] = next
                    var fallback = fail[current]
                    while (fallback != 0 && !children[fallback].containsKey(ch)) {
                        fallback = fail[fallback]
                    }
                    val target = children[fallback][ch] ?: 0
                    fail[next] = target
                    if (isTerminal[target]) {
                        isTerminal[next] = true
                    }
                }
            }

            val edgeStart = IntArray(nodeCount + 1)
            var totalEdges = 0
            for (i in 0 until nodeCount) {
                edgeStart[i] = totalEdges
                totalEdges += children[i].size
            }
            edgeStart[nodeCount] = totalEdges

            val edgeChars = CharArray(totalEdges)
            val edgeTargets = IntArray(totalEdges)
            var offset = 0
            for (i in 0 until nodeCount) {
                val edges = children[i]
                val count = edges.size
                if (count == 0) continue
                if (count == 1) {
                    val entry = edges.entries.first()
                    edgeChars[offset] = entry.key
                    edgeTargets[offset] = entry.value
                    offset++
                } else {
                    val keys = CharArray(count)
                    var k = 0
                    for (ch in edges.keys) {
                        keys[k++] = ch
                    }
                    keys.sort()
                    for (j in 0 until count) {
                        val ch = keys[j]
                        edgeChars[offset] = ch
                        edgeTargets[offset] = edges.getValue(ch)
                        offset++
                    }
                }
            }

            return AhoCorasickMatcher(
                edgeStart = edgeStart,
                edgeChars = edgeChars,
                edgeTargets = edgeTargets,
                fail = fail,
                isTerminal = isTerminal,
            )
        }
    }
}
