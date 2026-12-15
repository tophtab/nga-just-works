package sp.phone.profile;

import com.alibaba.fastjson2.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.CookieJar;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import sp.phone.http.bean.AdminForumsData;
import sp.phone.http.bean.ProfileData;
import sp.phone.http.bean.ReputationData;

/** Explicit-cookie fetch for a held account. It never uses the currently selected/global cookie jar. */
public final class ProfileOwnedTask {
    private static final int MAX_RESPONSE_BYTES = 512 * 1024;
    private static final OkHttpClient CLIENT = new OkHttpClient.Builder().cookieJar(CookieJar.NO_COOKIES)
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
            .connectTimeout(20, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build();
    private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
    private final gov.anzong.androidnga.http.OnHttpCallBack<ProfileData> callback;
    private volatile boolean cancelled;
    private Call call;

    public ProfileOwnedTask(gov.anzong.androidnga.http.OnHttpCallBack<ProfileData> callback) { this.callback = callback; }

    public void execute(String origin, String uid, String credential) {
        Request request = buildRequest(origin, uid, credential);
        if (request == null) { deliver(null); return; }
        call = CLIENT.newCall(request);
        call.enqueue(new Callback() {
            @Override public void onFailure(Call ignored, IOException error) { deliver(null); }
            @Override public void onResponse(Call ignored, Response response) {
                ProfileData data = null;
                try (Response owned = response) {
                    if (owned.isSuccessful() && owned.body() != null && owned.body().contentLength() <= MAX_RESPONSE_BYTES) {
                        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                        try (InputStream input = owned.body().byteStream()) {
                            byte[] buffer = new byte[8192]; int read;
                            while ((read = input.read(buffer)) != -1) {
                                if (bytes.size() + read > MAX_RESPONSE_BYTES) throw new IOException("profile too large");
                                bytes.write(buffer, 0, read);
                            }
                        }
                        data = parse(new String(bytes.toByteArray(), Charset.forName("GBK")));
                        if (data != null && !uid.equals(data.getUid())) data = null;
                    }
                } catch (IOException | RuntimeException parseError) { /* Do not retain or diagnose a body. */ }
                deliver(data);
            }
        });
    }

    static Request buildRequest(String origin, String uid, String credential) {
        String base = ProfileDataCache.normalizeOrigin(origin);
        if (base == null || !ProfileDataCache.validUid(uid) || !validCredential(credential)) return null;
        try {
            return new Request.Builder().url(base + "/nuke.php?__lib=ucp&__act=get&lite=js&noprefix&uid=" + uid)
                    .header("Referer", base + "/nuke.php?func=ucp&lite=jsx&uid=" + uid)
                    .header("Cookie", "ngaPassportUid=" + uid + "; ngaPassportCid=" + credential)
                    .header("X-User-Agent", "Nga_Official").build();
        } catch (IllegalArgumentException ignored) { return null; }
    }

    private void deliver(ProfileData data) {
        main.post(() -> {
            if (cancelled || callback == null) return;
            if (data == null) callback.onError("资料加载失败"); else callback.onSuccess(data);
        });
    }

    public void cancel() { cancelled = true; if (call != null) call.cancel(); }

    private static boolean validCredential(String value) {
        if (value == null || value.isEmpty() || value.length() > 512) return false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c <= 0x20 || c >= 0x7f || c == ';' || c == ',' || c == '"' || c == '\\') return false;
        }
        return true;
    }

    private static String orDefault(String value, String fallback) { return value == null || value.isEmpty() ? fallback : value; }

    private static String formatDate(String seconds) {
        try {
            long millis = Math.multiplyExact(Long.parseLong(seconds), 1000L);
            return new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault()).format(new java.util.Date(millis));
        } catch (NumberFormatException | ArithmeticException ignored) { return "N/A"; }
    }

    /** Parse only the established USER.PROFILE fields; raw response bytes leave scope immediately. */
    static ProfileData parse(String body) {
        JSONObject envelope = ProfileEnvelopeParser.parse(body);
        JSONObject data = envelope == null ? null : envelope.getJSONObject("data");
        JSONObject user = data == null ? null : data.getJSONObject("0");
        if (user == null || !ProfileDataCache.validUid(user.getString("uid"))
                || user.getString("username") == null) return null;
        ProfileData out = new ProfileData();
        out.setUid(user.getString("uid")); out.setUserName(user.getString("username"));
        out.setAvatarUrl(user.getString("avatar")); out.setMemberGroup(orDefault(user.getString("group"), "N/A"));
        out.setPostCount(orDefault(user.getString("posts"), "N/A")); out.setRegisterDate(formatDate(user.getString("regdate")));
        out.setMoney(orDefault(user.getString("money"), "0"));
        out.setFrame(orDefault(user.getString("fame"), "N/A")); out.setSign(orDefault(user.getString("sign"), "无签名")); out.ipLoc = user.getString("ipLoc");
        int verified = user.getIntValue("verified"); out.setNuked(verified == -1); out.setMuted(verified < -1);
        JSONObject buffs = user.getJSONObject("buffs");
        if (!out.isNuked() && buffs != null && buffs.containsKey("0")) {
            out.setMuted(true); out.setMutedTime(buffs.getString("0"));
        } else {
            String muteTime = user.getString("muteTime");
            if (!out.isNuked() && muteTime != null && !muteTime.isEmpty() && !"0".equals(muteTime)) { out.setMuted(true); out.setMutedTime(muteTime); }
        }
        JSONObject reputation = user.getJSONObject("reputation");
        if (reputation != null) {
            List<ReputationData> values = new ArrayList<>();
            for (int i = 0; i < Math.min(reputation.size(), 128); i++) {
                JSONObject item = reputation.getJSONObject(String.valueOf(i));
                if (item != null) values.add(new ReputationData(item.getString("0"), item.getString("1")));
            }
            out.setReputationEntryList(values);
        }
        JSONObject forums = user.getJSONObject("adminForums");
        if (forums != null) {
            List<AdminForumsData> values = new ArrayList<>();
            for (String fid : forums.keySet()) {
                if (values.size() == 128) break;
                values.add(new AdminForumsData(fid, forums.getString(fid)));
            }
            out.setAdminForums(values);
        }
        String email = user.getString("email"), phone = user.getString("phone");
        out.setEmailAddress(email == null ? "N/A" : email); out.setPhoneNumber(phone == null ? "N/A" : phone);
        return out;
    }
}
