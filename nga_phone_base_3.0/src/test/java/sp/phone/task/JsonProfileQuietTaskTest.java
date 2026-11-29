package sp.phone.task;

import static org.junit.Assert.*;

import com.justwen.androidnga.base.network.retrofit.RetrofitService;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import gov.anzong.androidnga.http.OnHttpCallBack;

import io.reactivex.plugins.RxJavaPlugins;
import io.reactivex.schedulers.Schedulers;
import io.reactivex.subjects.PublishSubject;
import sp.phone.http.bean.ProfileData;

/** Real task/parser/DTO/Rx chain; only the read-only Retrofit transport is replaced. */
public class JsonProfileQuietTaskTest {
    private final List<ProfileData> results = new ArrayList<>();
    private final List<String> errors = new ArrayList<>();
    private final List<String> urls = new ArrayList<>();
    private final List<Map<String, String>> headers = new ArrayList<>();
    private final PublishSubject<String> responses = PublishSubject.create();

    @Before public void setUp() {
        RxJavaPlugins.setIoSchedulerHandler(ignored -> Schedulers.trampoline());
        io.reactivex.android.plugins.RxAndroidPlugins.setInitMainThreadSchedulerHandler(ignored -> Schedulers.trampoline());
        io.reactivex.android.plugins.RxAndroidPlugins.setMainThreadSchedulerHandler(ignored -> Schedulers.trampoline());
    }
    @After public void tearDown() {
        RxJavaPlugins.reset();
        io.reactivex.android.plugins.RxAndroidPlugins.reset();
    }

    private JsonProfileLoadTask task() {
        RetrofitService service = (RetrofitService) Proxy.newProxyInstance(
                RetrofitService.class.getClassLoader(), new Class<?>[]{RetrofitService.class}, (proxy, method, args) -> {
                    assertEquals("get", method.getName());
                    assertEquals(2, args.length);
                    urls.add((String) args[0]);
                    headers.add((Map<String, String>) args[1]);
                    return responses;
                });
        return new JsonProfileLoadTask(new OnHttpCallBack<ProfileData>() {
            @Override public void onSuccess(ProfileData data) { results.add(data); }
            @Override public void onError(String error) { errors.add(error); }
        }, true, service);
    }

    private static String response() {
        return "window.script_muti_get_var_store={\"data\":{\"0\":{\"uid\":101,\"username\":\"Server Alice\","
                + "\"group\":\"会员\",\"posts\":123,\"fame\":15,\"sign\":\"hello\",\"avatar\":\"https://example.test/avatar.png\","
                + "\"verified\":0,\"regdate\":1}}}/*$js$*/";
    }

    @Test public void quietTaskReadsExistingEnvelopeWithoutGlobalDialogAccess() {
        task().execute("uid=101", "https://example.test/");
        responses.onNext(response());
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

    @Test public void quietCancellationDisposesRealObservableSubscription() {
        JsonProfileLoadTask task = task();
        task.execute("uid=101", "https://example.test/");
        assertTrue(responses.hasObservers());
        task.cancel();
        assertFalse(responses.hasObservers());
        responses.onNext(response());
        assertTrue(results.isEmpty());
        assertTrue(errors.isEmpty());
    }

    @Test public void quietFailureDoesNotTouchGlobalProgressDialog() {
        task().execute("uid=101", "https://example.test/");
        responses.onError(new IllegalStateException("offline"));
        assertTrue(results.isEmpty());
        assertEquals(1, errors.size());
        assertEquals("offline", errors.get(0));
    }
}
