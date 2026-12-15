package sp.phone.common;

/** Account fields only; replaces Room/Parcelable in the offline JVM boundary. */
public class User {
    private String userId;
    private String nickName;
    private String cid;
    private String avatarUrl;
    public User() {}
    public User(String uid, String name, String session) { userId = uid; nickName = name; cid = session; }
    public String getUserId() { return userId; }
    public void setUserId(String value) { userId = value; }
    public String getNickName() { return nickName; }
    public void setNickName(String value) { nickName = value; }
    public String getCid() { return cid; }
    public void setCid(String value) { cid = value; }
    public String getAvatarUrl() { return avatarUrl; }
    public void setAvatarUrl(String value) { avatarUrl = value; }
}
