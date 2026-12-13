package sp.phone.common;

import java.util.Objects;

/** Request-local classic profile identity; never saved, displayed, or logged with credentials. */
public final class ProfileActionOwner {
    private final String uid;
    private final String session;

    private ProfileActionOwner(User user) {
        uid = user == null ? null : user.getUserId();
        session = user == null ? null : user.getCid();
    }

    public static ProfileActionOwner capture(User user) {
        return new ProfileActionOwner(user);
    }

    public boolean sameSession(User current) {
        return Objects.equals(uid, current == null ? null : current.getUserId())
                && Objects.equals(session, current == null ? null : current.getCid());
    }

    @Override public String toString() {
        return "ProfileActionOwner(redacted)";
    }
}
