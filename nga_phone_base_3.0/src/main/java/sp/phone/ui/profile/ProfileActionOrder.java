package sp.phone.ui.profile;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

/** Presentation only: callers retain action availability, identity and guarded execution. */
public final class ProfileActionOrder {
    private static final List<String> SELF = Arrays.asList(
            "TOPICS", "REPLIES", "AVATAR", "REFRESH", "BROWSER", "COPY", "AI", "BLACKLIST");
    private static final List<String> OTHER = Arrays.asList(
            "TOPICS", "REPLIES", "MESSAGE", "AI", "BROWSER", "COPY", "REFRESH", "BLACKLIST");

    private ProfileActionOrder() {}

    public static int rank(String key, boolean selfProfile) {
        List<String> order = selfProfile ? SELF : OTHER;
        int index = order.indexOf(key);
        return index >= 0 ? index : order.size();
    }

    public static <T> List<T> ordered(List<T> available, boolean selfProfile, Function<T, String> key) {
        List<T> result = new ArrayList<>(available);
        result.sort(Comparator.comparingInt(value -> rank(key.apply(value), selfProfile)));
        return result;
    }
}
