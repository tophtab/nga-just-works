package sp.phone.common

import android.content.Context
import android.content.SharedPreferences
import com.justwent.androidnga.bu.UserManager as AccountUserManager
import gov.anzong.androidnga.activity.compose.filter.FilterManager
import gov.anzong.androidnga.common.PreferenceKey

class UserManagerImpl private constructor() : UserManager {

    @Volatile
    private var mAppContext: Context? = null

    @Volatile
    private var mAvatarPreferences: SharedPreferences? = null

    override fun initialize(context: Context) {
        mAppContext = context.applicationContext
    }

    private fun avatarPreferences(): SharedPreferences? {
        mAvatarPreferences?.let { return it }
        val context = mAppContext ?: return null
        return synchronized(this) {
            mAvatarPreferences ?: context.getSharedPreferences(
                PreferenceKey.PREFERENCE_AVATAR,
                Context.MODE_PRIVATE,
            ).also { mAvatarPreferences = it }
        }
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
        val cleanUrl = url.orEmpty()
        val uid = userId.toString()
        if (userId > 0 && cleanUrl.isNotBlank()) {
            avatarPreferences()?.edit()?.putString(uid, cleanUrl)?.apply()
        }
        AccountUserManager.setAvatarUrl(uid, cleanUrl)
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
        AccountUserManager.moveUser(from, to)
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

    override fun getAvatarUrl(uid: String?): String {
        if (uid.isNullOrBlank() || uid == "0") return ""
        val cached = avatarPreferences()?.getString(uid, "").orEmpty()
        if (cached.isNotBlank()) return cached
        return AccountUserManager.getUserList().firstOrNull { it.userId == uid }?.avatarUrl.orEmpty()
    }

    override fun clearAvatarUrl(): Boolean {
        val preferences = avatarPreferences() ?: return false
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
        fun getInstance(): UserManagerImpl = SingletonHolder.sInstance
    }
}
