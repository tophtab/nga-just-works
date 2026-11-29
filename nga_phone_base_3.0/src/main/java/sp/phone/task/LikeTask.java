package sp.phone.task;

import androidx.annotation.Nullable;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.justwen.androidnga.base.network.retrofit.RetrofitHelper;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import gov.anzong.androidnga.R;
import gov.anzong.androidnga.base.util.ContextUtils;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.schedulers.Schedulers;
import sp.phone.rxjava.BaseSubscriber;
import sp.phone.vote.PostVoteRepository;

/** topic_recommend transport. The caller owns the account epoch and once-only state reduction. */
public class LikeTask {
    public static final int SUPPORT = 1;
    public static final int OPPOSE = -1;
    public static final int STATE_NONE = 0;
    public static final int STATE_UP = 1;
    public static final int STATE_DOWN = -1;

    public interface VoteCallback {
        void onResult(String message, @Nullable Integer delta, int state);
    }

    /** Small test seam; the default implementation still uses the existing Retrofit/Rx stack. */
    public interface Transport {
        void post(Map<String, String> parameters, String cookie, Response response);
    }

    public interface Response {
        void onSuccess(String payload);
        void onFailure();
    }

    private final Transport transport;
    private final String failureMessage;

    public LikeTask() {
        this((parameters, cookie, response) -> RetrofitHelper.getInstance().getService()
                        .post(parameters, cookie)
                        .subscribeOn(Schedulers.io())
                        .observeOn(AndroidSchedulers.mainThread())
                        .subscribe(new BaseSubscriber<String>() {
                            @Override public void onNext(String payload) { response.onSuccess(payload); }
                            // BaseSubscriber only logs errors: explicitly finish so optimism can roll back.
                            @Override public void onError(Throwable error) { response.onFailure(); }
                            @Override public void onComplete() { response.onFailure(); }
                        }),
                ContextUtils.getString(R.string.network_error));
    }

    public LikeTask(Transport transport, String failureMessage) {
        this.transport = transport;
        this.failureMessage = failureMessage;
    }

    public void vote(PostVoteRepository.Request request, VoteCallback callback) {
        Map<String, String> parameters = new HashMap<>();
        parameters.put("__lib", "topic_recommend");
        parameters.put("__act", "add");
        parameters.put("raw", "3");
        parameters.put("__output", "8");
        parameters.put("value", String.valueOf(request.command));
        parameters.put("tid", String.valueOf(request.key.tid));
        parameters.put("pid", String.valueOf(request.key.pid));
        AtomicBoolean terminal = new AtomicBoolean();
        Response response = new Response() {
            @Override public void onSuccess(String payload) {
                if (!terminal.compareAndSet(false, true)) return;
                Integer delta = decodeDelta(payload);
                if (!PostVoteRepository.validDelta(request.command, delta)) {
                    callback.onResult(failureMessage, null, request.beforeChoice);
                    return;
                }
                String message;
                try { message = decodeConfirmedResult(payload); }
                catch (RuntimeException error) {
                    callback.onResult(failureMessage, null, request.beforeChoice);
                    return;
                }
                callback.onResult(message, delta, stateAfter(request.command, delta));
            }
            @Override public void onFailure() {
                if (terminal.compareAndSet(false, true)) callback.onResult(failureMessage, null, request.beforeChoice);
            }
        };
        try {
            // Both fields and Cookie belong to this request, not whichever account is active on IO.
            transport.post(Collections.unmodifiableMap(new HashMap<>(parameters)), request.cookieHeader(), response);
        } catch (RuntimeException error) {
            response.onFailure();
        }
    }

    /** Missing/zero/malformed/error deltas are not successful vote observations. */
    @Nullable static Integer decodeDelta(String payload) {
        try {
            JSONObject root = JSON.parseObject(payload);
            if (root == null || root.containsKey("error") || root.containsKey("__error")) return null;
            JSONObject data = root.getJSONObject("data");
            Object raw = data == null ? null : data.get("1");
            if (!(raw instanceof String) && !(raw instanceof Integer) && !(raw instanceof Long)) return null;
            String value = String.valueOf(raw).trim();
            if (!value.matches("-?[12]")) return null;
            return Integer.valueOf(value);
        } catch (RuntimeException error) {
            return null;
        }
    }

    public static int expectedState(int current, int like) {
        int target = like == SUPPORT ? STATE_UP : STATE_DOWN;
        return current == target ? STATE_NONE : target;
    }

    static int stateAfter(int like, int delta) {
        if (like == SUPPORT && delta > 0) return STATE_UP;
        if (like == OPPOSE && delta < 0) return STATE_DOWN;
        return STATE_NONE;
    }

    static String decodeResult(String payload) {
        // Preserve the shared decoder's nullable/string-coercion contract. Mutation success
        // requires the stricter message and delta validation in the transport boundary.
        return JSON.parseObject(payload).getJSONObject("data").getString("0");
    }

    private static String decodeConfirmedResult(String payload) {
        Object message = JSON.parseObject(payload).getJSONObject("data").get("0");
        if (!(message instanceof String) || ((String) message).trim().isEmpty()) throw new IllegalArgumentException("Missing vote result");
        return (String) message;
    }
}
