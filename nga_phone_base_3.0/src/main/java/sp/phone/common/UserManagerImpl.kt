package sp.phone.common

import android.content.Context
import android.content.SharedPreferences
import com.justwent.androidnga.bu.UserManager as AccountUserManager
import gov.anzong.androidnga.activity.compose.filter.FilterManager
import gov.anzong.androidnga.common.PreferenceKey

class UserManagerImpl private constructor() : UserManager {

    private var mAvatarPreferences: SharedPreferences? = null

    override fun initialize(context: Context) {
        mAvatarPreferences =
            context.getSharedPreferences(PreferenceKey.PREFERENCE_AVATAR, Context.MODE_PRIVATE)
    }

    override val activeUserIndex: Int
        get() = AccountUserManager.getActiveIndex()

    override val activeUser: User?
        get() = AccountUserManager.getActiveUser()

    override val userList: List<User>
        get() = AccountUserManager.getUserList()

    override fun hasValidUser(): Boolean = AccountUserManager.hasValidUser()

    override val cid: String
        get() = AccountUserManager.getActiveUser()?.cid ?: ""

    override val userName: String
        get() = AccountUserManager.getActiveUser()?.nickName ?: ""

    override fun setAvatarUrl(userId: Int, url: String?) {
        AccountUserManager.setAvatarUrl(userId.toString(), url ?: "")
    }

    override val userId: String
        get() = AccountUserManager.getActiveUser()?.userId ?: ""

    override fun setActiveUser(index: Int) {
        AccountUserManager.setActiveIndex(index)
    }

    override fun toggleUser(isNext: Boolean): Int = AccountUserManager.toggleUser(isNext)

    override fun addUser(user: User) {
        AccountUserManager.addUser(user)
    }

    override fun addUser(uid: String?, cid: String?, name: String?) {
        val user = User()
        user.cid = cid
        user.userId = uid ?: ""
        user.nickName = name
        addUser(user)
    }

    override fun removeUser(index: Int) {
        AccountUserManager.removeUser(index)
    }

    override val cookie: String
        get() = AccountUserManager.getCookie(AccountUserManager.getActiveUser())

    override fun getCookie(user: User?): String = AccountUserManager.getCookie(user)

    override val nextCookie: String
        get() = AccountUserManager.getNextCookie()

    override fun swapUser(from: Int, to: Int) {
    }

    override fun addToBlackList(authorName: String?, authorId: String?) {
        FilterManager.addFilterUser(authorName.orEmpty(), authorId.orEmpty())
    }

    override fun removeFromBlackList(authorId: String?) {
        FilterManager.removeFilterUser(authorId.orEmpty())
    }

    override val userSize: Int
        get() = AccountUserManager.getUserList().size

    override fun checkBlackList(authorId: String?): Boolean =
        authorId != null && FilterManager.filterUserById(authorId)

    override fun getAvatarUrl(uid: String?): String = ""

    override fun clearAvatarUrl(): Boolean {
        val preferences = mAvatarPreferences ?: return false
        return try {
            preferences.edit().clear().commit() && preferences.all.isEmpty()
        } catch (_: RuntimeException) {
            false
        }
    }

    private object SingletonHolder {
        val sInstance: UserManagerImpl = UserManagerImpl()
    }

    companion object {
        @JvmStatic
        fun getInstance(): UserManagerImpl = SingletonHolder.sInstance
    }
}
