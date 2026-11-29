package sp.phone.mvp.model.convert;


import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.alibaba.fastjson2.JSONReader;

import java.util.ArrayList;
import java.util.List;

import sp.phone.mvp.model.entity.NotificationInfo;
import sp.phone.mvp.model.entity.RecentReplyInfo;
import gov.anzong.androidnga.common.util.NLog;

public class ForumNotificationFactory {

    public static List<RecentReplyInfo> buildRecentReplyList(String content) {

        if (content.startsWith("window.script_muti_get_var_store=")) {
            content = content.substring("window.script_muti_get_var_store=".length());
        }

        List<RecentReplyInfo> infoList = new ArrayList<>();

        try {
            JSONObject obj = decodeNotificationData(content);
            JSONArray array = obj.getJSONArray("0");
            int unread = obj.getInteger("unread");
            if (array != null) {
                for (int i = 0; i < array.size(); i++) {
                    RecentReplyInfo info = buildRecentReplyInfo(array.getJSONObject(i));
                    info.setUnread(unread > 0);
                    infoList.add(info);
                }
            }
        } catch (Exception e) {
            NLog.e("buildRecentReplyList error" + e.getMessage());
        }
        return infoList;
    }

    static JSONObject decodeNotificationData(String payload) {
        // Legacy JS responses use unquoted numeric keys; keep string-key lookups working.
        return JSON.parseObject(payload, JSONReader.Feature.AllowUnQuotedFieldNames)
                .getJSONObject("data").getJSONObject("0");
    }

    private static RecentReplyInfo buildRecentReplyInfo(JSONObject obj) {

        String userName = obj.get("2").toString();
        String title = obj.get("5").toString();
        String tidStr = obj.get("6").toString();
        String pidStr;
        if (obj.containsKey("7")) {
            pidStr = obj.get("7").toString();
        } else {
            pidStr = obj.get("8").toString();
        }
        String timeStamp = obj.get("9").toString();

        String uid = obj.get("1").toString();
        int type = Integer.parseInt(obj.get("0").toString());
        RecentReplyInfo info = new RecentReplyInfo(type, userName, title, pidStr, tidStr);
        info.setTimeStamp(timeStamp);
        info.setUserId(uid);
        return info;

    }

    /** Owned badge reads need a strict success boundary; the legacy caller remains unchanged. */
    public static List<NotificationInfo> buildOwnedNotificationList(String content) {
        if (content == null) throw new IllegalArgumentException("Missing notification response");
        String prefix = "window.script_muti_get_var_store=";
        if (content.startsWith(prefix)) content = content.substring(prefix.length());
        JSONObject root = JSON.parseObject(content, JSONReader.Feature.AllowUnQuotedFieldNames);
        if (root == null || root.get("error") != null || !(root.get("data") instanceof JSONObject)) {
            throw new IllegalArgumentException("Notification query was not successful");
        }
        Object rawData = ((JSONObject) root.get("data")).get("0");
        if (!(rawData instanceof JSONObject)) throw new IllegalArgumentException("Missing notification data");
        JSONObject data = (JSONObject) rawData;
        int unread = ownedNonnegativeInt(data.get("unread"));
        List<NotificationInfo> result = new ArrayList<>();
        for (String key : new String[]{"0", "1"}) {
            Object value = data.get(key);
            if (value == null) continue;
            if (!(value instanceof JSONArray)) throw new IllegalArgumentException("Invalid notification list");
            JSONArray array = (JSONArray) value;
            for (Object item : array) {
                if (!(item instanceof JSONObject)) throw new IllegalArgumentException("Invalid notification entry");
                JSONObject entry = (JSONObject) item;
                ownedNonnegativeInt(entry.get("0"));
                if (!(entry.get("2") instanceof String)) throw new IllegalArgumentException("Invalid notification author");
                NotificationInfo info;
                if (key.equals("0")) {
                    if (!(entry.get("5") instanceof String)) throw new IllegalArgumentException("Invalid notification title");
                    ownedIdentifier(entry.get("1"));
                    ownedIdentifier(entry.get("6"));
                    ownedIdentifier(entry.get(entry.containsKey("7") ? "7" : "8"));
                    ownedIdentifier(entry.get("9"));
                    info = buildRecentReplyInfo(entry);
                } else {
                    info = buildMessageInfo(entry);
                }
                info.setUnread(unread > 0);
                result.add(info);
            }
        }
        if (unread > 0 && result.isEmpty()) throw new IllegalArgumentException("Unread snapshot has no entries");
        return result;
    }

    private static int ownedNonnegativeInt(Object value) {
        if (!(value instanceof Number) && !(value instanceof String)) {
            throw new IllegalArgumentException("Missing notification count or type");
        }
        try {
            int number = new java.math.BigDecimal(value.toString()).intValueExact();
            if (number < 0) throw new IllegalArgumentException("Negative notification count or type");
            return number;
        } catch (ArithmeticException | NumberFormatException invalid) {
            throw new IllegalArgumentException("Invalid notification count or type", invalid);
        }
    }

    private static void ownedIdentifier(Object value) {
        if (!(value instanceof Number) && !(value instanceof String)) throw new IllegalArgumentException("Missing notification identifier");
        if (!value.toString().matches("[0-9]+")) throw new IllegalArgumentException("Invalid notification identifier");
    }

    public static List<NotificationInfo> buildNotificationList(String content) {

        if (content.startsWith("window.script_muti_get_var_store=")) {
            content = content.substring("window.script_muti_get_var_store=".length());
        }

        List<NotificationInfo> infoList = new ArrayList<>();

        try {
            JSONObject obj = decodeNotificationData(content);
            if (obj != null) {
                int unread = obj.getInteger("unread");
                JSONArray array = obj.getJSONArray("0");
                if (array != null) {
                    for (int i = 0; i < array.size(); i++) {
                        RecentReplyInfo info = buildRecentReplyInfo(array.getJSONObject(i));
                        info.setUnread(unread > 0);
                        infoList.add(info);
                    }
                }

                array = obj.getJSONArray("1");
                if (array != null) {
                    for (int i = 0; i < array.size(); i++) {
                        NotificationInfo info = buildMessageInfo(array.getJSONObject(i));
                        info.setUnread(unread > 0);
                        infoList.add(info);
                    }
                }
            }

        } catch (Exception e) {
            NLog.e("buildNotificationList error " + e.getMessage());
        }
        return infoList;
    }

    private static NotificationInfo buildMessageInfo(JSONObject obj) {
        String userName = obj.get("2").toString();
        int type = Integer.parseInt(obj.get("0").toString());
        return new NotificationInfo(type, userName);
    }
}
