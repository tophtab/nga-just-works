package gov.anzong.androidnga.ui.reader.body

// PNG header dimensions from lib_core/src/main/assets. Indexed by file number, not panel order.
// Zero is a missing file. PostEmoticonBoundsTest checks every bundled file against BitmapFactory.
private val a2Bounds = intArrayOf(
    0, 86, 87, 85, 87, 91, 0, 86, 93, 96,
    89, 89, 90, 92, 84, 89, 87, 89, 86, 86,
    83, 92, 83, 89, 87, 86, 98, 91, 85, 0,
    88, 86, 93, 88, 0, 0, 85, 98, 104, 94,
    96, 99, 91, 0, 0, 84, 0, 85, 89, 87,
    0, 87, 84, 74, 87, 84,
).map { height -> if (height == 0) null else 100 to height }

private val ngBounds = intArrayOf(
    0, 66, 66, 66, 66, 66, 65, 67, 66, 66,
    66, 66, 67, 67, 67, 66, 66, 65, 67, 67,
    67, 66, 66, 66, 67, 66, 67, 65, 66, 68,
    67, 66, 67, 66, 67, 67, 66, 67, 46,
).map { width -> if (width == 0) null else width to 60 }

private val acBounds = 150 to 130
private val smallAcBounds = 100 to 86
private val pgBounds = 100 to 100
private val squareBounds = 60 to 60

/** Unknown and legacy paths keep the renderer's normal missing-asset fallback. */
internal fun bundledEmoticonBounds(path: String): Pair<Int, Int>? {
    if (!path.endsWith(".png")) return null
    return when {
        path.startsWith("ac/") -> when (path.fileNumber("ac/ac")) {
            in 0..42 -> acBounds
            43, 44 -> smallAcBounds
            else -> null
        }
        path.startsWith("a2/") -> a2Bounds.getOrNull(path.fileNumber("a2/a2_", padded = true))
        path.startsWith("ng/") -> ngBounds.getOrNull(path.fileNumber("ng/ng_"))
        path.fileNumber("pg/pg", padded = true) in 1..15 -> pgBounds
        path.fileNumber("pst/pt", padded = true) in 0..64 -> squareBounds
        path.fileNumber("dt/dt", padded = true) in 1..33 -> squareBounds
        else -> null
    }
}

// Accept only the pack's canonical one- or two-digit suffix, without allocating substrings.
private fun String.fileNumber(prefix: String, padded: Boolean = false): Int {
    if (!startsWith(prefix)) return -1
    val start = prefix.length
    val digits = length - start - ".png".length
    if (digits !in 1..2 || (padded && digits != 2)) return -1
    val first = this[start] - '0'
    if (first !in 0..9) return -1
    if (digits == 1) return first
    if (!padded && first == 0) return -1
    val second = this[start + 1] - '0'
    return if (second in 0..9) first * 10 + second else -1
}
