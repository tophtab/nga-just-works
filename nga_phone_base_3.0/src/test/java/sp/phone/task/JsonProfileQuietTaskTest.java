package sp.phone.task;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import gov.anzong.androidnga.http.OnHttpCallBack;
import sp.phone.http.bean.ProfileData;

/** Real task/parser/DTO/cancellation chain; only the read-only transport is replaced. */
public class JsonProfileQuietTaskTest {
    private final List<ProfileData> results = new ArrayList<>();
    private final List<String> errors = new ArrayList<>();
    private final List<String> urls = new ArrayList<>();
    private final List<Map<String, String>> headers = new ArrayList<>();
    private TaskCoroutineBridge.Mapper<ProfileData> lastMapper;
    private TaskCoroutineBridge.ValueCallback<ProfileData> lastSuccess;
    private TaskCoroutineBridge.ErrorCallback lastError;
    private boolean active;

    private JsonProfileLoadTask task() {
        JsonProfileLoadTask.Transport transport = (url, requestHeaders, mapper, onSuccess, onError) -> {
            urls.add(url);
            headers.add(requestHeaders);
            lastMapper = mapper;
            lastSuccess = onSuccess;
            lastError = onError;
            active = true;
            return () -> active = false;
        };
        return new JsonProfileLoadTask(new OnHttpCallBack<ProfileData>() {
            @Override public void onSuccess(ProfileData data) { results.add(data); }
            @Override public void onError(String error) { errors.add(error); }
        }, true, transport);
    }

    private static String response() {
        return "window.script_muti_get_var_store={\"data\":{\"0\":{\"uid\":101,\"username\":\"Server Alice\","
                + "\"group\":\"会员\",\"posts\":123,\"fame\":15,\"sign\":\"hello\",\"avatar\":\"https://example.test/avatar.png\","
                + "\"verified\":0,\"regdate\":1}}}/*$js$*/";
    }

    @Test public void quietTaskReadsExistingEnvelopeWithoutGlobalDialogAccess() {
        task().execute("uid=101", "https://example.test/");
        lastSuccess.onSuccess(lastMapper.map(response()));
        assertEquals(1, results.size());
        ProfileData profile = results.get(0);
        assertEquals("101", profile.getUid());
        assertEquals("Server Alice", profile.getUserName());
        assertEquals("会员", profile.getMemberGroup());
        assertEquals("123", profile.getPostCount());
        assertEquals("15", profile.getFrame());
        assertEquals("hello", profile.getSign());
        assertTrue(errors.isEmpty());
        assertEquals(1, urls.size());
        assertTrue(urls.get(0).endsWith("nuke.php?__lib=ucp&__act=get&lite=js&noprefix&uid=101"));
        assertTrue(headers.get(0).get("Referer").endsWith("nuke.php?func=ucp&lite=jsx&uid=101"));
    }

    @Test public void quietCancellationDisposesRealRequestHandle() {
        JsonProfileLoadTask task = task();
        task.execute("uid=101", "https://example.test/");
        assertTrue(active);
        task.cancel();
        assertFalse(active);
        lastSuccess.onSuccess(lastMapper.map(response()));
        assertTrue(results.isEmpty());
        assertTrue(errors.isEmpty());
    }

    @Test public void quietFailureDoesNotTouchGlobalProgressDialog() {
        task().execute("uid=101", "https://example.test/");
        lastError.onError(new IllegalStateException("offline"));
        assertTrue(results.isEmpty());
        assertEquals(1, errors.size());
        assertEquals("offline", errors.get(0));
    }
}
