package sp.phone.task;

import static org.junit.Assert.*;

import gov.anzong.androidnga.activity.compose.drawer.MiuixMyProfileCache;
import gov.anzong.androidnga.activity.compose.drawer.MiuixMyProfileController;
import gov.anzong.androidnga.activity.compose.drawer.MiuixMyProfileOwner;
import gov.anzong.androidnga.activity.compose.drawer.MiuixMyProfileTaskLoader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import kotlin.Unit;
import org.junit.Test;

/** Production controller -> production adapter -> real task/parser/DTO -> production UI state. */
public class MiuixProfileTaskChainTest {

    private static final class PendingCall {
        final TaskCoroutineBridge.Mapper<sp.phone.http.bean.ProfileData> mapper;
        final TaskCoroutineBridge.ValueCallback<sp.phone.http.bean.ProfileData> onSuccess;
        boolean cancelled;

        PendingCall(TaskCoroutineBridge.Mapper<sp.phone.http.bean.ProfileData> mapper,
                    TaskCoroutineBridge.ValueCallback<sp.phone.http.bean.ProfileData> onSuccess) {
            this.mapper = mapper;
            this.onSuccess = onSuccess;
        }

        void deliver(String raw) {
            onSuccess.onSuccess(mapper.map(raw));
        }
    }

    @Test public void accountSwitchCancelsRealTaskAndOnlyCurrentServerDtoReachesEmbeddedState() {
        Map<String, PendingCall> calls = new HashMap<>();
        List<String> urls = new ArrayList<>();
        JsonProfileLoadTask.Transport transport = (url, headers, mapper, onSuccess, onError) -> {
            urls.add(url);
            PendingCall call = new PendingCall(mapper, onSuccess);
            calls.put(url.endsWith("uid=101") ? "101" : "202", call);
            return () -> call.cancelled = true;
        };
        java.util.concurrent.atomic.AtomicReference<MiuixMyProfileOwner> active = new java.util.concurrent.atomic.AtomicReference<>();
        MiuixMyProfileTaskLoader loader = new MiuixMyProfileTaskLoader(new MiuixMyProfileCache(), active::get, (query, callback) -> {
            JsonProfileLoadTask task = new JsonProfileLoadTask(callback, true, transport);
            task.execute(query, "https://example.test/");
            return task::cancel;
        });
        MiuixMyProfileController controller = new MiuixMyProfileController(loader, state -> Unit.INSTANCE);
        active.set(MiuixMyProfileOwner.Companion.create("101", "Local A", null, "session-a"));
        controller.select(active.get());
        controller.load(false);
        assertFalse(calls.get("101").cancelled);
        active.set(MiuixMyProfileOwner.Companion.create("202", "Local B", null, "session-b"));
        controller.select(active.get());
        assertNull(controller.getState().getDetails());
        assertTrue(calls.get("101").cancelled);
        controller.load(false);
        calls.get("101").deliver(response("101", "Late A"));
        assertNull(controller.getState().getDetails());
        calls.get("202").deliver(response("202", "Server B"));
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
