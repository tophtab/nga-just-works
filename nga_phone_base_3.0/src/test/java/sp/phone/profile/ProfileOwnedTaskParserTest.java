package sp.phone.profile;

import static org.junit.Assert.*;
import org.junit.Test;
import sp.phone.http.bean.ProfileData;

/** No HTTP or Android invocation: exercise the actual bounded owned-account response decoder. */
public class ProfileOwnedTaskParserTest {
    @Test public void mapsTheEstablishedEnvelopeAndOnlyTheSummaryCanBePersisted() {
        ProfileData data = ProfileOwnedTask.parse("window.script_muti_get_var_store={\"data\":{\"0\":{\"uid\":\"202\",\"username\":\"Held user\",\"posts\":\"7\",\"money\":\"123\",\"regdate\":\"2001\",\"email\":\"private@example.invalid\",\"phone\":\"private-contact\",\"group\":\"member\",\"fame\":\"25\",\"sign\":\"signature\",\"verified\":0,\"muteTime\":\"0\",\"reputation\":{\"0\":{\"0\":\"R\",\"1\":\"12\"}},\"adminForums\":{\"414\":\"board\"}}}}/*$js$*/");
        assertEquals("202", data.getUid()); assertEquals("Held user", data.getUserName());
        assertEquals("25", data.getFrame()); assertEquals("signature", data.getSign());
        assertFalse(data.isMuted()); assertEquals(1, data.getAdminForums().size()); assertEquals(1, data.getReputationEntryList().size());
        assertEquals("private-contact", data.getPhoneNumber());
        ProfileCacheStore.ProfileSummary summary = ProfileCacheStore.ProfileSummary.fromProfileData(data,
                ProfileCacheStore.identityKey("https://bbs.nga.cn", "202", "synthetic-session"));
        assertNull(summary.toProfileData().getPhoneNumber()); assertNull(summary.toProfileData().getEmailAddress());
    }

    @Test public void requestUsesTheExplicitHeldIdentityAndFailsClosedForMalformedInputs() {
        okhttp3.Request request = ProfileOwnedTask.buildRequest("https://bbs.nga.cn/", "202", "held-session-b");
        assertNotNull(request);
        assertEquals("ngaPassportUid=202; ngaPassportCid=held-session-b", request.header("Cookie"));
        assertEquals("https://bbs.nga.cn/nuke.php?__lib=ucp&__act=get&lite=js&noprefix&uid=202", request.url().toString());
        assertNull(ProfileOwnedTask.buildRequest("https://example.invalid/", "202", "held-session-b"));
        assertNull(ProfileOwnedTask.buildRequest("https://bbs.nga.cn/", "002", "held-session-b"));
        assertNull(ProfileOwnedTask.buildRequest("https://bbs.nga.cn/", "202", "cid; ngaPassportUid=101"));
        assertNull(ProfileOwnedTask.buildRequest("https://bbs.nga.cn/", "202", "cid\nheader"));
        assertNull(ProfileOwnedTask.buildRequest("https://bbs.nga.cn/", "202", null));
    }

    @Test public void emptyMissingOrInvalidUidDataCannotCreateAnOwnedProfile() {
        assertNull(ProfileOwnedTask.parse(null));
        assertNull(ProfileOwnedTask.parse("{}"));
        assertNull(ProfileOwnedTask.parse("{\"data\":{\"0\":{\"uid\":\"001\",\"username\":\"Invalid\"}}}"));
        assertNull(ProfileOwnedTask.parse("{\"data\":{\"0\":{\"uid\":\"101\"}}}"));
        assertNull(ProfileOwnedTask.parse("{\"error\":\"denied\"}"));
    }

    @Test public void malformedEnvelopeFailsClosedRatherThanTreatingBodyTextAsProfileData() {
        assertThrows(IllegalArgumentException.class, () -> ProfileOwnedTask.parse("<html>denied</html>"));
        assertThrows(RuntimeException.class, () -> ProfileOwnedTask.parse("{\"data\":"));
    }
}
