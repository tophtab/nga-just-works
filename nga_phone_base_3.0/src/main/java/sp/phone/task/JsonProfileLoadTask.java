package sp.phone.task;

import com.alibaba.fastjson2.JSONObject;

import org.reactivestreams.Subscription;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import gov.anzong.androidnga.R;
import gov.anzong.androidnga.Utils;
import gov.anzong.androidnga.base.util.ContextUtils;
import gov.anzong.androidnga.common.PreferenceKey;
import gov.anzong.androidnga.http.OnHttpCallBack;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.annotations.NonNull;
import io.reactivex.disposables.Disposable;
import io.reactivex.schedulers.Schedulers;
import sp.phone.http.bean.AdminForumsData;
import sp.phone.http.bean.ProfileData;
import sp.phone.http.bean.ReputationData;
import sp.phone.profile.ProfileEnvelopeParser;
import com.justwen.androidnga.base.network.retrofit.RetrofitHelper;
import com.justwen.androidnga.base.network.retrofit.RetrofitService;
import sp.phone.rxjava.BaseSubscriber;
import sp.phone.util.ActivityUtils;
import sp.phone.util.StringUtils;

public class JsonProfileLoadTask {

    private OnHttpCallBack<ProfileData> mCallback;

    private String mErrorMsg;

    private final RetrofitService mService;

    private final boolean mQuiet;

    private Disposable mQuietDisposable;

    private Subscription mSubscription;

    public JsonProfileLoadTask(OnHttpCallBack<ProfileData> callback) {
        this(callback, false);
    }

    public JsonProfileLoadTask(OnHttpCallBack<ProfileData> callback, boolean quiet) {
        this(callback, quiet, RetrofitHelper.getInstance().getService());
    }

    JsonProfileLoadTask(OnHttpCallBack<ProfileData> callback, boolean quiet, RetrofitService service) {
        mCallback = callback;
        mService = service;
        mQuiet = quiet;
    }

    public void execute(String url) {
        execute(url, Utils.getNGAHost());
    }

    void execute(String url, String host) {
        Map<String, String> headers = new HashMap<>();
        headers.put("Referer", host + "nuke.php?func=ucp&lite=jsx&" + url);
        url = host + "nuke.php?__lib=ucp&__act=get&lite=js&noprefix&" + url;
        mService.get(url, headers)
                .subscribeOn(Schedulers.io())
                .observeOn(Schedulers.io())
                .map(this::parseJsonPage)
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(new BaseSubscriber<ProfileData>() {

                    @Override
                    public void onNext(@NonNull ProfileData profileData) {
                        if (!mQuiet) ActivityUtils.getInstance().dismiss();
                        mCallback.onSuccess(profileData);
                        mSubscription = null;
                    }

                    @Override
                    public void onError(@NonNull Throwable throwable) {
                        if (!mQuiet) ActivityUtils.getInstance().dismiss();
                        mCallback.onError(StringUtils.isEmpty(mErrorMsg) ? throwable.getMessage() : mErrorMsg);
                        mSubscription = null;
                    }

                    @Override
                    public void onSubscribe(@NonNull Subscription subscription) {
                        mSubscription = subscription;
                        super.onSubscribe(subscription);
                    }

                    @Override
                    public void onSubscribe(@NonNull Disposable disposable) {
                        super.onSubscribe(disposable);
                        // Observable uses Disposable, not Subscription. Preserve classic
                        // behaviour; quiet embedded owners must really cancel their request.
                        if (mQuiet) mQuietDisposable = disposable;
                    }
                });
    }

    public void cancel() {
        if (mQuietDisposable != null) {
            mQuietDisposable.dispose();
            mQuietDisposable = null;
        }
        if (mSubscription != null) {
            mSubscription.cancel();
        }
    }

    private ProfileData parseJsonPage(String js) {
        if (StringUtils.isEmpty(js)) {
            mErrorMsg = ContextUtils.getString(R.string.network_error);
            throw new IllegalStateException();
        }
        JSONObject obj = ProfileEnvelopeParser.parse(js);
        if (obj.containsKey("data")) {
            JSONObject dataObj = obj.getJSONObject("data");
            try {
                ProfileData ret = new ProfileData();
                dataObj = dataObj.getJSONObject("0");
                buildBasicInfo(ret, dataObj);
                buildReputation(ret, dataObj.getJSONObject("reputation"));
                buildAdminForums(ret, dataObj.getJSONObject("adminForums"));
                return ret;
            } catch (Exception ignored) {
                // A failed profile parse must not expose the raw profile in logs.
            }
        }
        obj = obj.getJSONObject("error");
        mErrorMsg = obj == null ? "二哥玩坏了或者你需要重新登录" : obj.getString("0");
        throw new IllegalStateException();
    }

    private void buildAdminForums(ProfileData ret, JSONObject obj) {
        if (obj != null) {
            List<AdminForumsData> entryList = new ArrayList<>();
            for (String key : obj.keySet()) {
                AdminForumsData entry = new AdminForumsData(key, obj.getString(key));
                entryList.add(entry);
            }
            ret.setAdminForums(entryList);
        }
    }

    private void buildReputation(ProfileData ret, JSONObject obj) {
        if (obj != null) {
            List<ReputationData> entryList = new ArrayList<>();
            for (int i = 0; i < obj.size(); i++) {
                JSONObject subObj = obj.getJSONObject(String.valueOf(i));
                if (subObj != null) {
                    ReputationData entry = new ReputationData(subObj.getString("0"), subObj.getString("1"));
                    entryList.add(entry);
                }
            }
            ret.setReputationEntryList(entryList);
        }
    }

    private void buildBasicInfo(ProfileData ret, JSONObject obj) {
        String defaultValue = "N/A";

        String money = obj.getString("money");
        ret.setMoney(StringUtils.isEmpty(money) ? "0" : money);

        String frame = obj.getString("fame");
        ret.setFrame(StringUtils.isEmpty(frame) ? defaultValue : frame);

        String posts = obj.getString("posts");
        ret.setPostCount(StringUtils.isEmpty(posts) ? defaultValue : posts);

        String email = obj.getString("email");
        ret.setEmailAddress(StringUtils.isEmpty(email) ? defaultValue : email);

        String phone = obj.getString("phone");
        ret.setPhoneNumber(StringUtils.isEmpty(phone) ? defaultValue : phone);

        String userName = obj.getString("username");
        ret.setUserName(StringUtils.isEmpty(userName) ? defaultValue : userName);

        String uid = obj.getString("uid");
        ret.setUid(StringUtils.isEmpty(uid) ? defaultValue : uid);

        String group = obj.getString("group");
        ret.setMemberGroup(StringUtils.isEmpty(group) ? defaultValue : group);

        ret.ipLoc = obj.getString("ipLoc");

        String verified = obj.getString("verified");
        if (!StringUtils.isEmpty(verified)) {
            int state = Integer.parseInt(verified);
            if (state == -1) {
                ret.setNuked(true);
            } else if (state < -1) {
                ret.setMuted(true);
            }
        }
        if (!ret.isNuked()) {
            JSONObject buffObj = obj.getJSONObject("buffs");
            if (buffObj != null && buffObj.containsKey("0")) {
                ret.setMutedTime(buffObj.getString("0"));
                ret.setMuted(true);
            } else if (!StringUtils.isEmpty(obj.getString("muteTime")) && !"0".equals(obj.getString("muteTime"))) {
                ret.setMuted(true);
                ret.setMutedTime("禁言至: " + StringUtils.timeStamp2Date1(obj.getString("muteTime")));
            }
        }
        String regdate = obj.getString("regdate");
        ret.setRegisterDate(StringUtils.isEmpty(regdate) ? defaultValue : StringUtils.timeStamp2Date1(regdate));

        String sign = obj.getString("sign");
        ret.setSign(StringUtils.isEmpty(sign) ? "无签名" : sign);

        ret.setAvatarUrl(obj.getString(PreferenceKey.PREFERENCE_AVATAR));
    }
}
