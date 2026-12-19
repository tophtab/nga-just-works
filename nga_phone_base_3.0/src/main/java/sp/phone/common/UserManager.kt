package sp.phone.common

import android.content.Context

interface UserManager {

    val userSize: Int

    val activeUser: User?

    fun initialize(context: Context)

    val activeUserIndex: Int

    val userList: List<User>

    fun hasValidUser(): Boolean

    fun setActiveUser(index: Int)

    fun toggleUser(isNext: Boolean): Int

    fun addUser(user: User)

    fun addUser(uid: String?, cid: String?, name: String?)

    fun removeUser(index: Int)

    fun swapUser(from: Int, to: Int)

    // User 类辅助接口

    val cookie: String

    fun getCookie(user: User?): String

    val nextCookie: String

    val userId: String

    val cid: String

    val userName: String

    fun setAvatarUrl(userId: Int, url: String?)

    // 黑名单

    fun addToBlackList(authorName: String?, authorId: String?)

    fun removeFromBlackList(authorId: String?)

    fun checkBlackList(authorId: String?): Boolean

    fun getAvatarUrl(uid: String?): String

    fun clearAvatarUrl(): Boolean
}
