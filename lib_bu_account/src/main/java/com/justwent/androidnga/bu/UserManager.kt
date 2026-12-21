package com.justwent.androidnga.bu

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.base.utils.ThreadProvider
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.db.AppDatabase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import sp.phone.common.User
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong

object UserManager {

    /**
     * Immutable account snapshot for Compose / Flow observers.
     * [version] increments on every mutation so [StateFlow] never drops updates
     * when [User.equals] treats two instances with the same `userId` as equal
     * (e.g. credential re-login, nickname change, or avatar URL refresh).
     */
    data class AccountState(
        val users: List<User>,
        val activeIndex: Int,
        val version: Long = 0L,
    ) {
        val activeUser: User?
            get() = users.getOrNull(activeIndex)
    }

    fun interface ActiveIndexListener {
        fun onActiveIndexChanged(index: Int)
    }

    fun interface UserListListener {
        fun onUserListChanged(users: List<User>)
    }

    fun interface Subscription : AutoCloseable {
        override fun close()
    }

    private val stateVersion = AtomicLong(0L)
    private val _accountState: MutableStateFlow<AccountState>
    val accountState: StateFlow<AccountState>

    private val activeIndexListeners = CopyOnWriteArrayList<ActiveIndexListener>()
    private val userListListeners = CopyOnWriteArrayList<UserListListener>()

    @Volatile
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
            _accountState = MutableStateFlow(AccountState(users, selected, stateVersion.get()))
            accountState = _accountState.asStateFlow()
            activeUser = users.getOrNull(selected)
        } finally {
            AccountStartupObserver.accountInitializationFinished(initializationStarted)
        }
    }

    private fun updateState(
        users: List<User>,
        activeIndex: Int,
        notifyIndex: Boolean = false,
        notifyUsers: Boolean = false,
    ) {
        _accountState.value = AccountState(users, activeIndex, stateVersion.incrementAndGet())
        if (notifyIndex) {
            for (listener in activeIndexListeners) {
                listener.onActiveIndexChanged(activeIndex)
            }
        }
        if (notifyUsers) {
            for (listener in userListListeners) {
                listener.onUserListChanged(users)
            }
        }
    }

    fun observeActiveIndex(listener: ActiveIndexListener): Subscription {
        activeIndexListeners.add(listener)
        return Subscription { activeIndexListeners.remove(listener) }
    }

    fun observeUserList(listener: UserListListener): Subscription {
        userListListeners.add(listener)
        return Subscription { userListListeners.remove(listener) }
    }

    /**
     * Lifecycle-bound account observation: fires synchronously while [owner] is at least STARTED,
     * coalesces updates while STOPPED and delivers them on ON_START, and removes itself on ON_DESTROY.
     */
    fun observeAccountChanges(
        owner: LifecycleOwner,
        onActiveIndexChanged: ActiveIndexListener? = null,
        onUserListChanged: UserListListener? = null,
    ): Subscription {
        val lifecycle = owner.lifecycle
        if (lifecycle.currentState == Lifecycle.State.DESTROYED) {
            return Subscription {}
        }
        var closed = false
        var pendingIndex = false
        var pendingUsers = false
        val indexListener = onActiveIndexChanged?.let { callback ->
            ActiveIndexListener { index ->
                if (closed) return@ActiveIndexListener
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                    pendingIndex = false
                    callback.onActiveIndexChanged(index)
                } else {
                    pendingIndex = true
                }
            }
        }
        val usersListener = onUserListChanged?.let { callback ->
            UserListListener { users ->
                if (closed) return@UserListListener
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                    pendingUsers = false
                    callback.onUserListChanged(users)
                } else {
                    pendingUsers = true
                }
            }
        }
        lateinit var unsubscribe: () -> Unit
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    if (!closed && pendingIndex) {
                        pendingIndex = false
                        onActiveIndexChanged?.onActiveIndexChanged(getActiveIndex())
                    }
                    if (!closed && pendingUsers) {
                        pendingUsers = false
                        onUserListChanged?.onUserListChanged(getUserList())
                    }
                }
                Lifecycle.Event.ON_DESTROY -> unsubscribe()
                else -> Unit
            }
        }
        unsubscribe = {
            if (!closed) {
                closed = true
                indexListener?.let { activeIndexListeners.remove(it) }
                usersListener?.let { userListListeners.remove(it) }
                lifecycle.removeObserver(lifecycleObserver)
            }
        }
        indexListener?.let { activeIndexListeners.add(it) }
        usersListener?.let { userListListeners.add(it) }
        lifecycle.addObserver(lifecycleObserver)
        return Subscription { unsubscribe() }
    }

    private fun saveUsers() {
        ThreadProvider.runOnSingleThread {
            synchronized(this) {
                AppDatabase.getInstance().userDao()
                    .updateUsers(*getUserList().toTypedArray<User>())
            }
        }
    }

    fun hasValidUser(): Boolean {
        return activeUser != null && getUserList().isNotEmpty()
    }

    public fun getActiveIndex(): Int {
        return _accountState.value.activeIndex
    }

    fun getActiveUser(): User? {
        return activeUser
    }

    public fun setActiveIndex(index: Int) {
        val users = getUserList()
        activeUser = users[index]
        PreferenceUtils.putData(PreferenceKey.USER_ACTIVE_INDEX, index)
        updateState(users = users, activeIndex = index, notifyIndex = true)
    }

    fun toggleUser(isNext: Boolean): Int {
        val activeUserIndex = getNextActiveIndex(isNext)
        setActiveIndex(activeUserIndex)
        return activeUserIndex
    }

    public fun getNextActiveIndex(isNext: Boolean): Int {
        val size = getUserList().size
        if (size == 0) {
            return -1
        }
        val activeIndex = getActiveIndex()

        val index = if (isNext) activeIndex + 1 else activeIndex + size - 1
        return index % size
    }

    fun addUser(user: User) {
        val userList = getUserList().toMutableList()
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
        val activeIndex = getActiveIndex()
        activeUser = userList[activeIndex]
        updateState(users = userList, activeIndex = activeIndex, notifyUsers = true)
        saveUsers()
    }

    fun addUser(uid: String, cid: String, name: String) {
        val user = User(uid, name, cid)
        addUser(user)
    }

    fun addUserAndSelect(uid: String, cid: String, name: String) {
        val user = User(uid, name, cid)
        val users = getUserList().toMutableList()
        var index = users.indexOfFirst { it.userId == uid }
        if (index < 0) {
            users.add(user)
            index = users.lastIndex
        } else {
            users[index] = user
        }
        activeUser = user
        PreferenceUtils.putData(PreferenceKey.USER_ACTIVE_INDEX, index)
        updateState(users = users, activeIndex = index, notifyUsers = true, notifyIndex = true)
        saveUsers()
    }

    fun removeUser(index: Int) {
        val userList = getUserList().toMutableList()
        val user = userList.removeAt(index)
        var activeIndex = getActiveIndex()
        if (activeIndex >= index) {
            activeIndex -= 1
        }

        if (activeIndex >= userList.size || activeIndex < 0) {
            activeIndex = 0
        }
        activeUser = userList.getOrNull(activeIndex)
        PreferenceUtils.putData(PreferenceKey.USER_ACTIVE_INDEX, activeIndex)
        updateState(users = userList, activeIndex = activeIndex, notifyIndex = true, notifyUsers = true)
        ThreadProvider.runOnSingleThread {
            AppDatabase.getInstance().userDao().removeUsers(user)
        }
    }

    fun getUserList(): List<User> {
        return _accountState.value.users
    }

    fun clearUsersInMemory() {
        activeUser = null
        updateState(users = emptyList(), activeIndex = 0, notifyUsers = true, notifyIndex = true)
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
        return getCookie(getUserList()[next])
    }

    fun setAvatarUrl(uid: String, url: String) {
        val users = getUserList()
        users.forEach {
            if (it.userId == uid) {
                if (it.avatarUrl != url) {
                    it.avatarUrl = url
                    updateState(
                        users = users.toList(),
                        activeIndex = getActiveIndex(),
                        notifyUsers = false,
                    )
                    ThreadProvider.runOnSingleThread {
                        AppDatabase.getInstance().userDao().updateUsers(it)
                    }
                }
                return
            }
        }
    }

}
