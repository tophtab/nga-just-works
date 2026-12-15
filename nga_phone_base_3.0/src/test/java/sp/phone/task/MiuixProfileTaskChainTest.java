package sp.phone.task;

import static org.junit.Assert.*;

import com.justwen.androidnga.base.network.retrofit.RetrofitService;
import gov.anzong.androidnga.activity.compose.drawer.MiuixMyProfileCache;
import gov.anzong.androidnga.activity.compose.drawer.MiuixMyProfileController;
import gov.anzong.androidnga.activity.compose.drawer.MiuixMyProfileOwner;
import gov.anzong.androidnga.activity.compose.drawer.MiuixMyProfileTaskLoader;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import kotlin.Unit;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import io.reactivex.plugins.RxJavaPlugins;
import io.reactivex.schedulers.Schedulers;
import io.reactivex.subjects.PublishSubject;

/** Production controller -> production adapter -> real task/parser/DTO -> production UI state. */
public class MiuixProfileTaskChainTest {
    @Before public void setUp() {
        RxJavaPlugins.setIoSchedulerHandler(ignored -> Schedulers.trampoline());
        io.reactivex.android.plugins.RxAndroidPlugins.setInitMainThreadSchedulerHandler(ignored -> Schedulers.trampoline());
        io.reactivex.android.plugins.RxAndroidPlugins.setMainThreadSchedulerHandler(ignored -> Schedulers.trampoline());
    }
    @After public void tearDown() {
        RxJavaPlugins.reset();
        io.reactivex.android.plugins.RxAndroidPlugins.reset();
    }

    @Test public void accountSwitchCancelsRealTaskAndOnlyCurrentServerDtoReachesEmbeddedState() {
        Map<String, PublishSubject<String>> responses = new HashMap<>();
        List<String> urls = new ArrayList<>();
        RetrofitService service = (RetrofitService) Proxy.newProxyInstance(
                RetrofitService.class.getClassLoader(), new Class<?>[]{RetrofitService.class}, (proxy, method, args) -> {
                    assertEquals("get", method.getName());
                    String url = (String) args[0];
                    urls.add(url);
                    PublishSubject<String> subject = PublishSubject.create();
                    responses.put(url.endsWith("uid=101") ? "101" : "202", subject);
                    return subject;
                });
        java.util.concurrent.atomic.AtomicReference<MiuixMyProfileOwner> active = new java.util.concurrent.atomic.AtomicReference<>();
        MiuixMyProfileTaskLoader loader = new MiuixMyProfileTaskLoader(new MiuixMyProfileCache(), active::get, (query, callback) -> {
            JsonProfileLoadTask task = new JsonProfileLoadTask(callback, true, service);
            task.execute(query, "https://example.test/");
            return task::cancel;
        });
        MiuixMyProfileController controller = new MiuixMyProfileController(loader, state -> Unit.INSTANCE);
        active.set(MiuixMyProfileOwner.Companion.create("101", "Local A", null, "session-a"));
        controller.select(active.get());
        controller.load(false);
        assertTrue(responses.get("101").hasObservers());
        active.set(MiuixMyProfileOwner.Companion.create("202", "Local B", null, "session-b"));
        controller.select(active.get());
        assertNull(controller.getState().getDetails());
        assertFalse(responses.get("101").hasObservers());
        controller.load(false);
        responses.get("101").onNext(response("101", "Late A"));
        assertNull(controller.getState().getDetails());
        responses.get("202").onNext(response("202", "Server B"));
        responses.get("202").onComplete();
        assertEquals("202", controller.getState().getDetails().getUid());
        assertEquals("Server B", controller.getState().getDetails().getName());
        assertEquals("会员", controller.getState().getDetails().getGroup());
        assertEquals("123", controller.getState().getDetails().getPostCount());
        assertEquals("1.5", controller.getState().getDetails().getFame());
        assertEquals("B signature", controller.getState().getDetails().getSignature());
        assertFalse(controller.getState().getLoading());
        active.set(null);
        controller.select(null);
        assertNull(controller.getState().getDetails());
        controller.load(false);
        assertEquals(2, urls.size());
    }

    private static String response(String uid, String name) {
        return "window.script_muti_get_var_store={\"data\":{\"0\":{\"uid\":" + uid + ",\"username\":\"" + name + "\","
                + "\"group\":\"会员\",\"posts\":123,\"fame\":15,\"sign\":\"B signature\",\"verified\":0,\"regdate\":1}}}/*$js$*/";
    }
}
