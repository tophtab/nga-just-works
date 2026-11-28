package sp.phone.mvp.model.convert;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.List;
import sp.phone.mvp.model.entity.NotificationInfo;
import sp.phone.mvp.model.entity.RecentReplyInfo;

/** Owned badge reads must distinguish an authoritative zero from a failed response. */
public class OwnedNotificationDecodeTest {
    @Test public void explicitEmptyAndZeroRemainSuccessful() {
        assertTrue(ForumNotificationFactory.buildOwnedNotificationList("{\"data\":{\"0\":{\"unread\":0,\"0\":[],\"1\":[]}}}").isEmpty());
        assertTrue(ForumNotificationFactory.buildOwnedNotificationList("{\"data\":{\"0\":{\"unread\":0}}}").isEmpty());
    }
    @Test public void validLegacyWrapperAndNumericKeysKeepReplyFields() {
        List<NotificationInfo> result = ForumNotificationFactory.buildOwnedNotificationList(
            "window.script_muti_get_var_store={data:{0:{unread:1,0:[{0:1,1:42,2:\"fixture\",5:\"fixture title\",6:123,7:456,9:1700000000}]}}}");
        assertEquals(1,result.size()); assertTrue(result.get(0).isUnread());
        assertEquals("456",((RecentReplyInfo)result.get(0)).getPidStr());
    }
    @Test public void businessErrorIsNeverReportedAsAnEmptySuccess() {
        for (String raw : new String[]{"{\"error\":{\"0\":\"login required\"}}", "{\"data\":{\"0\":{\"unread\":0}},\"error\":{\"0\":\"expired\"}}"}) {
            assertThrows(RuntimeException.class, () -> ForumNotificationFactory.buildOwnedNotificationList(raw));
        }
    }
    @Test public void malformedAndMissingEnvelopeCannotClearAKnownCount() {
        for (String raw : new String[]{"{", "{}", "null", "<html>login</html>", "{\"data\":{}}", "{\"data\":{\"0\":{}}}"}) {
            assertThrows("Payload must fail closed",RuntimeException.class, () -> ForumNotificationFactory.buildOwnedNotificationList(raw));
        }
    }
    @Test public void oneBrokenEntryRejectsTheEntireOwnedSnapshot() {
        String raw = "{\"data\":{\"0\":{\"unread\":1,\"0\":[{\"0\":1,\"1\":42,\"2\":\"fixture\",\"5\":\"fixture title\",\"6\":123,\"7\":456,\"9\":1700000000},{}]}}}";
        assertThrows(RuntimeException.class, () -> ForumNotificationFactory.buildOwnedNotificationList(raw));
    }
    @Test public void invalidCountsAndArrayShapesAreNotValidZero() {
        for (String body : new String[]{"{\"unread\":-1}","{\"unread\":1.5}","{\"unread\":\"bad\"}","{\"unread\":1}","{\"unread\":0,\"0\":{}}","{\"unread\":0,\"1\":[null]}"}) {
            assertThrows(RuntimeException.class, () -> ForumNotificationFactory.buildOwnedNotificationList("{\"data\":{\"0\":"+body+"}}"));
        }
    }
}
