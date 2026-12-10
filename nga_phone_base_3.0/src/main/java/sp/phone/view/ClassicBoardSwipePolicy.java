package sp.phone.view;

/** Pure axis/edge policy; Android owns stream dispatch, not this class. */
public final class ClassicBoardSwipePolicy {
    private ClassicBoardSwipePolicy() { }
    public enum Direction { NONE, PREVIOUS, NEXT }

    public static Direction direction(float dx, float dy, float touchSlop) {
        if (Math.abs(dx) <= touchSlop || Math.abs(dx) <= Math.abs(dy)) return Direction.NONE;
        return dx < 0 ? Direction.NEXT : Direction.PREVIOUS;
    }

    /** Zero-based target in the current projected order. Never wraps. */
    public static Integer target(int index, int count, Direction direction) {
        if (count <= 1 || index < 0 || index >= count) return null;
        if (direction == Direction.PREVIOUS && index > 0) return index - 1;
        if (direction == Direction.NEXT && index + 1 < count) return index + 1;
        return null;
    }
}
