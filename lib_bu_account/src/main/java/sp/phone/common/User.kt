package sp.phone.common

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Ignore
import androidx.room.PrimaryKey
import gov.anzong.androidnga.common.base.JavaBean

/**
 * @author Justwen
 * @date 2017/12/26
 */
@Entity(tableName = "users")
class User() : JavaBean {

    @JvmField
    @ColumnInfo(name = "cid")
    var mCid: String? = null

    @JvmField
    @PrimaryKey
    @ColumnInfo(name = "uid")
    var mUserId: String = ""

    @JvmField
    @ColumnInfo(name = "nick_name")
    var mNickName: String? = null

    @JvmField
    @ColumnInfo(name = "avatar_url")
    var mAvatarUrl: String? = null

    var avatarUrl: String?
        @Ignore get() = mAvatarUrl
        set(value) {
            mAvatarUrl = value
        }

    var userId: String
        @Ignore get() = mUserId
        set(value) {
            mUserId = value
        }

    var cid: String?
        @Ignore get() = mCid
        set(value) {
            mCid = value
        }

    var nickName: String?
        @Ignore get() = mNickName
        set(value) {
            mNickName = value
        }

    override fun equals(other: Any?): Boolean {
        return other is User && mUserId == other.userId
    }

    override fun hashCode(): Int {
        return mUserId.hashCode()
    }

    override fun toString(): String {
        return "User{" +
            "mUserId='$mUserId'" +
            ", mNickName='$mNickName'" +
            ", mAvatarUrl='$mAvatarUrl'" +
            '}'
    }

    fun toShortString(): String = "$mUserId/$mNickName"

    companion object {
        // Keep a single no-arg JVM constructor so Room KSP and legacy FastJSON 1
        // deserializers resolve User() without requiring kotlin-reflect.
        operator fun invoke(
            userId: String,
            nickName: String?,
            cid: String?,
        ): User = User().apply {
            mUserId = userId
            mNickName = nickName
            mCid = cid
        }

        operator fun invoke(userId: String, nickName: String?): User = User().apply {
            mUserId = userId
            mNickName = nickName
        }
    }
}
