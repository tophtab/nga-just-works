package sp.phone.replycontext;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/** Only exclusion facts, no credentials/body cache; follows an actual response through reader handoff. */
public final class ReplyContextOrigin {
    private static final Set<Object> UNVERIFIED = Collections.newSetFromMap(new WeakHashMap<>());
    private ReplyContextOrigin() { }
    public static synchronized void unverified(Object response) {
        if (response != null) UNVERIFIED.add(response);
    }
    public static synchronized boolean canLoadExternally(Object response) {
        return response != null && !UNVERIFIED.contains(response);
    }
}
