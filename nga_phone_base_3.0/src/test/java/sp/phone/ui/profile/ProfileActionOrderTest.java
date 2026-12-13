package sp.phone.ui.profile;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

/** Real Android-free presentation policy; never decides permission or creates an action. */
public class ProfileActionOrderTest {
    @Test public void selfProfilePutsCommonActionsInTheFirstThreePairs() {
        List<String> available = Arrays.asList("AI", "TOPICS", "REPLIES", "AVATAR", "BROWSER", "COPY", "REFRESH");
        assertEquals(Arrays.asList("TOPICS", "REPLIES", "AVATAR", "REFRESH", "BROWSER", "COPY", "AI"),
                ProfileActionOrder.ordered(available, true, value -> value));
        assertEquals("Input belongs to the action owner, not the sorter", "AI", available.get(0));
    }

    @Test public void otherProfilePairsTopicsRepliesThenMessageAndAi() {
        List<String> available = Arrays.asList("AI", "MESSAGE", "BLACKLIST", "TOPICS", "REPLIES", "BROWSER", "COPY", "REFRESH");
        assertEquals(Arrays.asList("TOPICS", "REPLIES", "MESSAGE", "AI", "BROWSER", "COPY", "REFRESH", "BLACKLIST"),
                ProfileActionOrder.ordered(available, false, value -> value));
    }

    @Test public void selfUnblockEntryStaysLastIfTheIdentityOwnerProvidesIt() {
        assertEquals(Arrays.asList("TOPICS", "REPLIES", "AVATAR", "REFRESH", "BROWSER", "COPY", "AI", "BLACKLIST"),
                ProfileActionOrder.ordered(Arrays.asList("BLACKLIST", "AI", "TOPICS", "REPLIES", "AVATAR", "BROWSER", "COPY", "REFRESH"),
                        true, value -> value));
    }

    @Test public void unloadedAndFilteredActionsDoNotCreateMissingTools() {
        assertEquals(Arrays.asList("REFRESH", "BROWSER", "COPY"),
                ProfileActionOrder.ordered(Arrays.asList("COPY", "BROWSER", "REFRESH"), true, value -> value));
        assertEquals(Collections.singletonList("REFRESH"),
                ProfileActionOrder.ordered(Collections.singletonList("REFRESH"), false, value -> value));
        assertEquals(Collections.emptyList(),
                ProfileActionOrder.ordered(Collections.<String>emptyList(), true, value -> value));
        assertFalse(ProfileActionOrder.ordered(Arrays.asList("TOPICS", "AI"), true, value -> value).contains("BLACKLIST"));
    }

    @Test public void changingTargetOnlyChangesOrderNotMembershipOrObjectIdentity() {
        final class Entry {
            final String key;
            Entry(String key) { this.key = key; }
        }
        Entry ai = new Entry("AI"), refresh = new Entry("REFRESH"), copy = new Entry("COPY");
        List<Entry> input = Arrays.asList(ai, refresh, copy);
        List<Entry> own = ProfileActionOrder.ordered(input, true, entry -> entry.key);
        List<Entry> other = ProfileActionOrder.ordered(input, false, entry -> entry.key);
        assertSame(refresh, own.get(0));
        assertSame(copy, own.get(1));
        assertSame(ai, own.get(2));
        assertSame(ai, other.get(0));
        assertSame(copy, other.get(1));
        assertSame(refresh, other.get(2));
        assertEquals(3, input.size());
    }
}
