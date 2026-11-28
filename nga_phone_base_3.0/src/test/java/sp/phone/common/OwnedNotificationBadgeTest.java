package sp.phone.common;

import static org.junit.Assert.*;
import org.junit.Test;

/** Real production reducer; no Android, account globals, persistence or HTTP fixtures. */
public class OwnedNotificationBadgeTest {
    private OwnedNotificationBadge selected() {
        OwnedNotificationBadge badge = new OwnedNotificationBadge();
        badge.select("101", "fixture-cookie-a");
        return badge;
    }

    @Test public void successIncludingEmptyOrZeroReplacesPreviousCount() {
        OwnedNotificationBadge badge = selected();
        assertTrue(badge.success(badge.begin(), 8));
        assertEquals(8, badge.count());
        assertTrue(badge.success(badge.begin(), 0));
        assertEquals(0, badge.count());
        assertTrue(badge.success(badge.begin(), -1));
        assertEquals(0, badge.count());
    }

    @Test public void errorRetainsOnlyTheCurrentOwnersLastSuccessfulCount() {
        OwnedNotificationBadge badge = selected();
        badge.success(badge.begin(), 8);
        OwnedNotificationBadge.Request failure = badge.begin();
        assertTrue(badge.error(failure));
        assertEquals(8, badge.count());
        assertFalse(badge.success(failure, 100));
        badge.select("202", "fixture-cookie-b");
        assertEquals(0, badge.count());
        assertFalse(badge.error(failure));
    }

    @Test public void sameIndexAndUnrelatedListSignalsDoNotRevokeTheOwner() {
        OwnedNotificationBadge badge = selected();
        badge.success(badge.begin(), 8);
        OwnedNotificationBadge.Request pending = badge.begin();
        badge.select("101", "fixture-cookie-a");
        badge.select("101", "fixture-cookie-a");
        assertEquals(8, badge.count());
        assertTrue(badge.success(pending, 9));
        assertEquals(9, badge.count());
    }

    @Test public void switchAwayAndBackRejectsLateAAndB() {
        OwnedNotificationBadge badge = selected();
        OwnedNotificationBadge.Request oldA = badge.begin();
        badge.select("202", "fixture-cookie-b");
        OwnedNotificationBadge.Request oldB = badge.begin();
        badge.select("101", "fixture-cookie-a");
        assertFalse(badge.success(oldA, 8));
        assertFalse(badge.success(oldB, 100));
        assertEquals(0, badge.count());
        assertTrue(badge.success(badge.begin(), 2));
        assertEquals(2, badge.count());
    }

    @Test public void refreshedCookieRevokesOldRequestEvenWithSameUid() {
        OwnedNotificationBadge badge = selected();
        OwnedNotificationBadge.Request old = badge.begin();
        badge.select("101", "fixture-cookie-a-refreshed");
        assertFalse(badge.success(old, 8));
        assertEquals(0, badge.count());
        assertEquals("fixture-cookie-a-refreshed", badge.begin().cookie());
    }

    @Test public void guestClearsAndDoesNotCreateRequests() {
        OwnedNotificationBadge badge = selected();
        badge.success(badge.begin(), 8);
        OwnedNotificationBadge.Request old = badge.begin();
        badge.select(null, null);
        assertEquals(0, badge.count());
        assertNull(badge.begin());
        assertFalse(badge.success(old, 9));
    }

    @Test public void openingInboxClearsCurrentBadgeAndInvalidatesOldInFlight() {
        OwnedNotificationBadge badge = selected();
        badge.success(badge.begin(), 8);
        OwnedNotificationBadge.Request old = badge.begin();
        badge.clear();
        assertEquals(0, badge.count());
        assertFalse(badge.success(old, 100));
        assertTrue(badge.success(badge.begin(), 1));
        assertEquals(1, badge.count());
    }

    @Test public void latestQueryWinsAndEachCallbackIsTerminal() {
        OwnedNotificationBadge badge = selected();
        OwnedNotificationBadge.Request older = badge.begin();
        OwnedNotificationBadge.Request latest = badge.begin();
        assertFalse(badge.success(older, 100));
        assertTrue(badge.success(latest, 8));
        assertFalse(badge.success(latest, 9));
        assertFalse(badge.error(latest));
        assertEquals(8, badge.count());
    }

    @Test public void foreignStoreCannotCompleteARequestAndCredentialsAreRedacted() {
        OwnedNotificationBadge first = selected();
        OwnedNotificationBadge second = selected();
        OwnedNotificationBadge.Request request = first.begin();
        assertFalse(second.success(request, 8));
        assertFalse(request.toString().contains("fixture-cookie"));
        assertFalse(first.toString().contains("fixture-cookie"));
    }
}
