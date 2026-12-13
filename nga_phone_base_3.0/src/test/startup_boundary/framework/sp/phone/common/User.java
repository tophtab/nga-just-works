package sp.phone.common;
/** Synthetic rows only; the account entity/Android parcel boundary is not under test. */
public final class User {
    private String userId = "", nickName = "", cid = "", avatarUrl = "";
    public User() {} public User(String id, String name, String cookie) { userId=id; nickName=name; cid=cookie; }
    public String getUserId() { return userId; } public void setUserId(String value) { userId=value; }
    public String getNickName() { return nickName; } public void setNickName(String value) { nickName=value; }
    public String getCid() { return cid; } public void setCid(String value) { cid=value; }
    public String getAvatarUrl() { return avatarUrl; } public void setAvatarUrl(String value) { avatarUrl=value; }
}
