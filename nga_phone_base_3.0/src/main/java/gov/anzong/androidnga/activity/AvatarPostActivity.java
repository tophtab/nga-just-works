package gov.anzong.androidnga.activity;

import android.content.Intent;
import android.os.Bundle;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;

import sp.phone.common.User;
import sp.phone.common.UserManagerImpl;

/** Compatibility only. Neither URL entry nor an upload chain remains owned by this Activity. */
@Deprecated
public class AvatarPostActivity extends BaseActivity {
    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setResult(RESULT_CANCELED);
        if (savedInstanceState != null) { finish(); return; }
        AvatarChangeFlow.start(this, () -> {
            User user = UserManagerImpl.getInstance().getActiveUser();
            if (user != null) setResult(123, new Intent().putExtra("avatar", user.getAvatarUrl()));
        }, this::finish);
    }

    // Preserve these package-local decoder seams for the existing regression tests only.
    static JSONObject decodeResultData(String payload, String field) {
        return (JSONObject) JSON.parseObject(payload).get(field);
    }
    static String selectReplyResult(JSONObject selected) {
        return selected == null ? "发送失败" : selected.getString("0");
    }
}
