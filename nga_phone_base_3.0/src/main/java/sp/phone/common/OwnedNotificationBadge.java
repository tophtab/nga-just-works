package sp.phone.common;

import java.util.Objects;

/**
 * One selected account's in-memory unread reply badge. No preferences, cookie persistence,
 * polling or Android dependencies. All callers are confined to NotificationController's main thread.
 */
public final class OwnedNotificationBadge {
    private String uid;
    private String cookie;
    private long generation;
    private int count;
    private Request pending;

    /** Immutable request credentials and ownership epoch; never print the Cookie. */
    public static final class Request {
        private final OwnedNotificationBadge source;
        private final long generation;
        private final String uid;
        private final String cookie;

        private Request(OwnedNotificationBadge source, long generation, String uid, String cookie) {
            this.source = source;
            this.generation = generation;
            this.uid = uid;
            this.cookie = cookie;
        }

        public String cookie() { return cookie; }
        @Override public String toString() { return "NotificationRequest(redacted)"; }
    }

    public void select(String uid, String cookie) {
        if (uid == null || cookie == null || uid.isEmpty() || cookie.isEmpty()) {
            uid = null;
            cookie = null;
        }
        if (Objects.equals(this.uid, uid) && Objects.equals(this.cookie, cookie)) return;
        this.uid = uid;
        this.cookie = cookie;
        clear();
    }

    public Request begin() {
        if (uid == null) return null;
        pending = new Request(this, generation, uid, cookie);
        return pending;
    }

    private boolean finish(Request request) {
        if (request == null || request.source != this || request != pending
                || request.generation != generation || !Objects.equals(request.uid, uid)) return false;
        pending = null;
        return true;
    }

    public boolean success(Request request, int count) {
        if (!finish(request)) return false;
        this.count = Math.max(0, count);
        return true;
    }

    /** A transport failure is terminal, but does not erase an already known count. */
    public boolean error(Request request) { return finish(request); }

    /** Inbox entry only clears local UI state and revokes old requests; never marks server messages read. */
    public void clear() {
        generation++;
        pending = null;
        count = 0;
    }

    public int count() { return count; }
    @Override public String toString() { return "OwnedNotificationBadge(redacted)"; }
}
