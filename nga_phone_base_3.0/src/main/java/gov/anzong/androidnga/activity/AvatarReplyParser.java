package gov.anzong.androidnga.activity;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;

/** Accept only the known NGA success message in the data envelope, not error or HTML text. */
final class AvatarReplyParser {
    static final String SUCCESS = "操作成功 你可能需要重新登录以显示新的头像";
    private AvatarReplyParser() { }
    static boolean isSuccess(String body) {
        if (body == null) return false;
        String payload = body.replace("/*$js$*/", "").trim();
        int trailingComment = payload.indexOf("/*error fill content");
        if (trailingComment >= 0) payload = payload.substring(0, trailingComment).trim();
        String prefix = "window.script_muti_get_var_store=";
        if (payload.startsWith(prefix)) payload = payload.substring(prefix.length()).trim();
        if (payload.endsWith(";")) payload = payload.substring(0, payload.length() - 1).trim();
        try {
            JSONObject root = JSON.parseObject(payload);
            if (root == null || root.get("error") != null) return false;
            Object data = root.get("data");
            if (!(data instanceof JSONObject)) return false;
            Object message = ((JSONObject) data).get("0");
            return SUCCESS.equals(message);
        } catch (RuntimeException ignored) {
            return false;
        }
    }
}
