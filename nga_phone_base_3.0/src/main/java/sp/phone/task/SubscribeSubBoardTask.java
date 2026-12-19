package sp.phone.task;

import android.os.Handler;
import android.os.Looper;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.justwen.androidnga.base.network.retrofit.RetrofitHelper;

import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

import gov.anzong.androidnga.common.util.ForumUtils;
import gov.anzong.androidnga.http.OnHttpCallBack;
import okhttp3.Request;
import sp.phone.common.User;
import sp.phone.common.UserManagerImpl;
import sp.phone.mvp.model.entity.SubBoard;

/** BOARD.SUBSCRIPTION.SET. One-shot transport; subscription operations own completion lifetime. */
public class SubscribeSubBoardTask {
    private static volatile Executor sIoExecutor;
    private static volatile Executor sMainExecutor;

    private static final class DefaultExecutors {
        static final Executor IO = Executors.newCachedThreadPool(runnable -> {
            Thread thread = new Thread(runnable, "sub-board-subscription");
            thread.setDaemon(true);
            return thread;
        });
        static final Executor MAIN = new Executor() {
            private volatile Handler handler;

            @Override
            public void execute(Runnable command) {
                Handler mainHandler = handler;
                if (mainHandler == null) {
                    mainHandler = new Handler(Looper.getMainLooper());
                    handler = mainHandler;
                }
                mainHandler.post(command);
            }
        };
    }

    public static void setExecutorsForTest(Executor ioExecutor, Executor mainExecutor) {
        sIoExecutor = ioExecutor;
        sMainExecutor = mainExecutor;
    }

    private static Executor ioExecutor() {
        Executor override = sIoExecutor;
        return override != null ? override : DefaultExecutors.IO;
    }

    private static Executor mainExecutor() {
        Executor override = sMainExecutor;
        return override != null ? override : DefaultExecutors.MAIN;
    }

    private SubBoardSubscriptionClient mService;
    public SubscribeSubBoardTask() {
        mService = new SubBoardSubscriptionClient();
    }

    /** Applies the captured target, independent of a switch's transient UI state. */
    public void setSubscribed(SubBoard subBoard, boolean subscribed, OnHttpCallBack<String> callBack) {
        if (subscribed) {
            subscribe(subBoard, callBack);
        } else {
            unsubscribe(subBoard, callBack);
        }
    }

    public void subscribe(SubBoard subBoard, final OnHttpCallBack<String> callBack) {
        try {
            observe(mService.post(getUrl(subBoard, true)), callBack, "取消屏蔽成功，请刷新界面！");
        } catch (RuntimeException invalid) {
            callBack.onError(SubBoardSubscriptionClient.failure(invalid, false).getMessage());
        }
    }

    public void unsubscribe(SubBoard subBoard, final OnHttpCallBack<String> callBack) {
        try {
            observe(mService.post(getUrl(subBoard, false)), callBack, "屏蔽子板块成功，请刷新界面！");
        } catch (RuntimeException invalid) {
            callBack.onError(SubBoardSubscriptionClient.failure(invalid, false).getMessage());
        }
    }

    private static void observe(SubBoardSubscriptionClient.Submission submission,
                                OnHttpCallBack<String> callBack, String successMessage) {
        Executor main = mainExecutor();
        ioExecutor().execute(() -> submission.enqueue(new SubBoardSubscriptionClient.Listener() {
            @Override public void onError(SubBoardSubscriptionClient.Failure failure) {
                String message = SubBoardSubscriptionClient.failure(failure, true).getMessage();
                main.execute(() -> callBack.onError(message));
            }
            @Override public void onSuccess(String text) {
                main.execute(() -> {
                    JSONObject envelope = parseEnvelope(text);
                    if (isSuccessfulResponse(envelope)) {
                        callBack.onSuccess(successMessage);
                    } else if (envelope != null && envelope.containsKey("error")) {
                        callBack.onError(rejectionMessage(envelope.get("error")));
                    } else {
                        JSONObject data = data(envelope);
                        if (data != null && data.containsKey("error")) {
                            callBack.onError(rejectionMessage(data.get("error")));
                        } else {
                            // HTTP 200, HTML, malformed/unknown data and incidental text do not
                            // confirm this write. Retain the last saved value and release pending.
                            callBack.onError(SubBoardSubscriptionClient.UNKNOWN_MESSAGE);
                        }
                    }
                });
            }
        }));
    }

    private static JSONObject parseEnvelope(String response) {
        try {
            String text = response.trim();
            String marker = "/*$js$*/";
            if (text.startsWith(marker)) text = text.substring(marker.length());
            if (text.endsWith(marker)) text = text.substring(0, text.length() - marker.length());
            return JSON.parseObject(text);
        } catch (RuntimeException malformed) { return null; }
    }

    private static JSONObject data(JSONObject envelope) {
        if (envelope == null) return null;
        Object data = envelope.get("data");
        return data instanceof JSONObject ? (JSONObject) data : null;
    }

    private static boolean isSuccessfulResponse(JSONObject envelope) {
        // Preserve the existing structured success contract, never broaden an unknown body.
        if (envelope == null || envelope.containsKey("error")) return false;
        JSONObject data = data(envelope);
        if (data == null || data.containsKey("error")) return false;
        Object message = data.get("0");
        return message instanceof String && ((String) message).contains("成功");
    }

    private static String rejectionMessage(Object error) {
        Object message = error instanceof JSONObject ? ((JSONObject) error).get("0") : error;
        if (!(message instanceof String) || ((String) message).isEmpty()) return "服务器拒绝了订阅设置。";
        String text = ((String) message).replaceAll("[\\p{Cntrl}]", " ");
        return "服务器拒绝订阅设置：" + text.substring(0, Math.min(text.length(), 512));
    }

    /** Legacy name retained for the UI boundary; now returns the fully captured HTTPS Request. */
    private Request getUrl(SubBoard subBoard, boolean isSubscribe) {
        int type = subBoard.getType();
        String action = SubBoardSubscriptionAction.forTarget(type, isSubscribe);
        String parentFid = subBoard.getParentFidStr();
        String fid = type == 1 ? subBoard.getTidStr() : String.valueOf(subBoard.getFid());
        UserManagerImpl manager = UserManagerImpl.getInstance();
        User user = manager.getActiveUser();
        boolean selected = user != null || manager.getUserSize() > 0;
        SubBoardSubscriptionClient.Snapshot snapshot = new SubBoardSubscriptionClient.Snapshot(
                ForumUtils.getAvailableDomain(), selected, user == null ? null : user.getUserId(),
                user == null ? null : user.getCid(), RetrofitHelper.getInstance().getUserAgent());
        return snapshot.request(type, parentFid, fid, action);
    }
}
