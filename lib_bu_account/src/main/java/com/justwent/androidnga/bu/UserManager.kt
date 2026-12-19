package com.justwent.androidnga.bu

import androidx.lifecycle.MutableLiveData
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.base.utils.ThreadProvider
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.db.AppDatabase
import sp.phone.common.User

object UserManager {

    private val activeIndexLiveData: MutableLiveData<Int>
    private val userListLiveData: MutableLiveData<List<User>>
    private var activeUser: User?

    init {
        val initializationStarted = AccountStartupObserver.accountInitializationStarted()
        try {
            val saved = PreferenceUtils.getData(PreferenceKey.USER_ACTIVE_INDEX, 0)
            val readStarted = AccountStartupObserver.accountReadStarted()
            val users = try {
                AccountStartupObserver.firstDatabaseUseStarted()
                AppDatabase.getInstance().userDao().loadUser().orEmpty()
            } finally {
                AccountStartupObserver.accountReadFinished(readStarted)
            }
            val selected = saved.takeIf { it in users.indices } ?: 0
            // All readers see the same first snapshot, even before the main queue drains.
            userListLiveData = MutableLiveData(users)
            activeIndexLiveData = MutableLiveData(selected)
            activeUser = users.getOrNull(selected)
        } finally {
            AccountStartupObserver.accountInitializationFinished(initializationStarted)
        }
    }

    private fun saveUsers() {
        ThreadProvider.runOnSingleThread {
            synchronized(this) {
                AppDatabase.getInstance().userDao()
                    .updateUsers(*userListLiveData.value!!.toTypedArray<User>())
            }
        }
    }

    fun hasValidUser(): Boolean {
        return activeUser != null && userListLiveData.value?.isNotEmpty() == true
    }

    public fun getActiveIndex(): Int {
        return activeIndexLiveData.value!!
    }

    public fun getActiveIndexLiveData(): MutableLiveData<Int> {
        return activeIndexLiveData
    }

    fun getActiveUser(): User? {
        return activeUser
    }

    public fun setActiveIndex(index: Int) {
        activeIndexLiveData.value = index
        activeUser = userListLiveData.value!![index]
        PreferenceUtils.putData(PreferenceKey.USER_ACTIVE_INDEX, index)
    }

    fun toggleUser(isNext: Boolean): Int {
        val activeUserIndex = getNextActiveIndex(isNext)
        setActiveIndex(activeUserIndex)
        return activeUserIndex
    }

    public fun getNextActiveIndex(isNext: Boolean): Int {
        val size = userListLiveData.value!!.size
        if (size == 0) {
            return -1
        }
        val activeIndex = activeIndexLiveData.value!!

        val index = if (isNext) activeIndex + 1 else activeIndex + size - 1
        return index % size
    }

    fun addUser(user: User) {
        val userList = userListLiveData.value!!.toMutableList()
        var index: Int? = null
        for (i in userList.indices) {
            if (userList[i].userId == user.userId) {
                index = i
                break
            }
        }
        if (index == null) {
            userList.add(user)
        } else {
            userList[index] = user
        }
        activeUser = userList[activeIndexLiveData.value!!]
        userListLiveData.value = userList
        saveUsers()
    }

    fun addUser(uid: String, cid: String, name: String) {
        val user = User(uid, name, cid)
        addUser(user)
    }

    fun addUserAndSelect(uid: String, cid: String, name: String) {
        val user = User(uid, name, cid)
        val users = userListLiveData.value!!.toMutableList()
        var index = users.indexOfFirst { it.userId == uid }
        if (index < 0) {
            users.add(user)
            index = users.lastIndex
        } else {
            users[index] = user
        }
        userListLiveData.value = users
        activeIndexLiveData.value = index
        activeUser = user
        PreferenceUtils.putData(PreferenceKey.USER_ACTIVE_INDEX, index)
        saveUsers()
    }

    fun removeUser(index: Int) {
        val userList = userListLiveData.value!!.toMutableList()
        val user = userList.removeAt(index)
        var activeIndex = activeIndexLiveData.value!!
        if (activeIndex >= index) {
            activeIndex -= 1
        }

        if (activeIndex >= userList.size || activeIndex < 0) {
            activeIndex = 0
        }
        if (userList.isEmpty()) {
            activeUser = null
            activeIndex = 0
            activeIndexLiveData.value = 0
            PreferenceUtils.putData(PreferenceKey.USER_ACTIVE_INDEX, activeIndex)
        } else {
            setActiveIndex(activeIndex)
        }
        userListLiveData.value = userList
        ThreadProvider.runOnSingleThread {
            AppDatabase.getInstance().userDao().removeUsers(user)
        }
    }

    fun getUserListLiveData(): MutableLiveData<List<User>> {
        return userListLiveData
    }

    fun getUserList(): List<User> {
        return userListLiveData.value!!
    }

    fun getCookie(user: User? = activeUser): String {
        user?.let {
            if (!it.cid.isNullOrEmpty() && it.userId.isNotEmpty()) {
                return "ngaPassportUid=" + it.userId + "; ngaPassportCid=" + it.cid
            }
        }
        return ""
    }

    fun getNextCookie(): String {
        val next = getNextActiveIndex(true)
        return getCookie(userListLiveData.value!![next])
    }

    fun setAvatarUrl(uid: String, url: String) {
        userListLiveData.value?.forEach {
            if (it.userId == uid) {
                if (it.avatarUrl != url) {
                    it.avatarUrl = url
                    ThreadProvider.runOnSingleThread {
                        AppDatabase.getInstance().userDao().updateUsers(it)
                    }
                }
                return
            }
        }
    }

}
