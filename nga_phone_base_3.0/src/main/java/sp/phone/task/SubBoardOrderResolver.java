package sp.phone.task;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import sp.phone.mvp.model.entity.SubBoard;

/** Local display order only. Never owns subscription state or metadata. */
public final class SubBoardOrderResolver {
    private SubBoardOrderResolver() {}

    /** Same complete row identity as SubscriptionOperations.Key, excluding its in-memory session. */
    public static String key(SubBoard board) {
        if (board == null) return null;
        return "v1:" + board.getType() + ":" + board.getFid() + ":" + board.getStid() + ":"
                + stringPart(board.getTidStr()) + stringPart(board.getParentFidStr());
    }

    // Length prefixes keep null/empty, delimiters and arbitrary original strings distinct.
    private static String stringPart(String value) {
        return value == null ? "-1:" : value.length() + ":" + value;
    }

    public static List<String> keys(List<SubBoard> boards) {
        LinkedHashSet<String> keys = new LinkedHashSet<>();
        if (boards != null) for (SubBoard board : boards) {
            String key = key(board);
            if (key != null) keys.add(key);
        }
        return new ArrayList<>(keys);
    }

    /** Fresh original beans, first metadata occurrence wins; stale/duplicate keys are harmless. */
    public static List<SubBoard> project(List<SubBoard> current, List<String> saved) {
        Map<String, SubBoard> remaining = new LinkedHashMap<>();
        if (current != null) for (SubBoard board : current) {
            String key = key(board);
            if (key != null && !remaining.containsKey(key)) remaining.put(key, board);
        }
        List<SubBoard> result = new ArrayList<>(remaining.size());
        if (saved != null) for (String key : saved) {
            SubBoard board = remaining.remove(key);
            if (board != null) result.add(board);
        }
        result.addAll(remaining.values());
        return result;
    }

    /** Position-only move, not swap. Caller owns notifications and the single guarded drop save. */
    public static boolean move(List<SubBoard> projection, int from, int to) {
        if (projection == null || from < 0 || to < 0 || from >= projection.size()
                || to >= projection.size() || from == to) return false;
        projection.add(to, projection.remove(from));
        return true;
    }

    /** One list generation; snapshots row references/order, never copies checked state or metadata. */
    public static final class Drag {
        private final List<SubBoard> owner;
        private final List<SubBoard> initialRows;
        private final List<String> initialKeys;
        private List<SubBoard> lastRows;
        private boolean active = true;

        public Drag(List<SubBoard> projection) {
            owner = projection;
            initialRows = projection == null ? new ArrayList<>() : new ArrayList<>(projection);
            initialKeys = keys(projection);
            lastRows = new ArrayList<>(initialRows);
        }
        public boolean isCurrent(List<SubBoard> projection) {
            if (!active || projection == null || projection != owner || projection.size() != lastRows.size()) return false;
            for (int i = 0; i < projection.size(); i++) if (projection.get(i) != lastRows.get(i)) return false;
            return true;
        }
        public boolean move(List<SubBoard> projection, int from, int to) {
            if (!isCurrent(projection) || !SubBoardOrderResolver.move(projection, from, to)) return false;
            lastRows = new ArrayList<>(projection);
            return true;
        }
        public boolean changed(List<SubBoard> projection) {
            return isCurrent(projection) && !initialKeys.equals(keys(projection));
        }
        public boolean cancel(List<SubBoard> projection) {
            boolean restore = isCurrent(projection);
            active = false;
            if (restore) {
                projection.clear();
                projection.addAll(initialRows);
            }
            return restore;
        }
        public void finish() { active = false; }
    }
}
