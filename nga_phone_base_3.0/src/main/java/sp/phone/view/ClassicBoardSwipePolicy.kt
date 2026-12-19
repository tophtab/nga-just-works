package sp.phone.view

import kotlin.math.abs

/** Pure axis/edge policy; Android owns stream dispatch, not this class. */
object ClassicBoardSwipePolicy {
    enum class Direction { NONE, PREVIOUS, NEXT }

    @JvmStatic
    fun direction(dx: Float, dy: Float, touchSlop: Float): Direction {
        if (abs(dx) <= touchSlop || abs(dx) <= abs(dy)) return Direction.NONE
        return if (dx < 0f) Direction.NEXT else Direction.PREVIOUS
    }

    /** Zero-based target in the current projected order. Never wraps. */
    @JvmStatic
    fun target(index: Int, count: Int, direction: Direction): Int? {
        if (count <= 1 || index < 0 || index >= count) return null
        if (direction == Direction.PREVIOUS && index > 0) return index - 1
        if (direction == Direction.NEXT && index + 1 < count) return index + 1
        return null
    }
}
