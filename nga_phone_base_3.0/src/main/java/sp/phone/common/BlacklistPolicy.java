package sp.phone.common;

/** Shared UID-only policy. Display names and route labels never grant self permissions. */
public final class BlacklistPolicy {
    private BlacklistPolicy() { }

    public static boolean isSelf(String targetUid, String currentUid) {
        return targetUid != null && !targetUid.isEmpty() && targetUid.equals(currentUid);
    }

    public static boolean canAdd(String targetUid, String currentUid) {
        return targetUid != null && targetUid.matches("[1-9][0-9]*") && !isSelf(targetUid, currentUid);
    }

    /** A legacy self entry is removable only on an explicit user action. */
    public static boolean canToggle(String targetUid, String currentUid, boolean alreadyBlocked) {
        return alreadyBlocked || canAdd(targetUid, currentUid);
    }
}
