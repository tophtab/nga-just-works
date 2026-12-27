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

    private const val KEY_USER_SNAPSHOT = "user_list_snapshot_v1"

    private val stateVersion = AtomicLong(0L)
    private val stateLock = Any()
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
                readUserSnapshot() ?: run {
                    AccountStartupObserver.firstDatabaseUseStarted()
                    val loaded = AppDatabase.getInstance().userDao().loadUser().orEmpty()
                    writeUserSnapshot(loaded)
                    loaded
                }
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

    private fun readUserSnapshot(): List<User>? {
        val raw = PreferenceUtils.getDefaultPreferences().getString(KEY_USER_SNAPSHOT, null)
            ?: return null
        return UserSnapshotCodec.decode(raw)
    }

    private fun writeUserSnapshot(users: List<User>) {
        PreferenceUtils.putData(KEY_USER_SNAPSHOT, UserSnapshotCodec.encode(users))
    }

    private fun updateState(
        users: List<User>,
        activeIndex: Int,
        notifyIndex: Boolean = false,
        notifyUsers: Boolean = false,
    ) {
        synchronized(stateLock) {
            _accountState.value = AccountState(users, activeIndex, stateVersion.incrementAndGet())
        }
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
        synchronized(stateLock) {
            val current = _accountState.value
            val user = current.users.getOrNull(index) ?: return
            activeUser = user
            PreferenceUtils.putData(PreferenceKey.USER_ACTIVE_INDEX, index)
            _accountState.value = AccountState(current.users, index, stateVersion.incrementAndGet())
        }
        for (listener in activeIndexListeners) listener.onActiveIndexChanged(index)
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
        synchronized(stateLock) {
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
            writeUserSnapshot(userList)
            updateState(users = userList, activeIndex = activeIndex, notifyUsers = true)
            saveUsers()
        }
    }

    fun addUser(uid: String, cid: String, name: String) {
        val user = User(uid, name, cid)
        addUser(user)
    }

    fun addUserAndSelect(uid: String, cid: String, name: String) {
        synchronized(stateLock) {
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
            writeUserSnapshot(users)
            PreferenceUtils.putData(PreferenceKey.USER_ACTIVE_INDEX, index)
            updateState(users = users, activeIndex = index, notifyUsers = true, notifyIndex = true)
            saveUsers()
        }
    }

    /** Keeps the legacy swap API used by the app while persisting only the account snapshot. */
    fun moveUser(from: Int, to: Int) {
        val current = _accountState.value
        val moved = UserOrderPolicy.move(current.users, current.activeIndex, from, to) ?: return
        commitUserOrder(current.version, current.users, moved.users)
    }

    /** A reorder may only permute the exact accounts present when the gesture started. */
    fun commitUserOrder(expectedVersion: Long, expectedUsers: List<User>, orderedUsers: List<User>): Boolean =
        synchronized(stateLock) {
            val current = _accountState.value
            if (current.version != expectedVersion || current.users !== expectedUsers ||
                orderedUsers.size != current.users.size || orderedUsers == current.users
            ) return false

            // User.equals compares only UID. Check identity as well, so a stale login or
            // avatar can never replace a current one. Removing each entry also rejects duplicates.
            val remaining = current.users.associateBy { it.userId }.toMutableMap()
            val snapshot = orderedUsers.toList()
            if (snapshot.any { remaining.remove(it.userId) !== it }) return false
            val activeIndex = snapshot.indexOfFirst { it === current.activeUser }
            if (activeIndex < 0) return false

            PreferenceUtils.edit()
                .putString(KEY_USER_SNAPSHOT, UserSnapshotCodec.encode(snapshot))
                .putInt(PreferenceKey.USER_ACTIVE_INDEX, activeIndex)
                .apply()
            activeUser = snapshot[activeIndex]
            updateState(
                users = snapshot,
                activeIndex = activeIndex,
                notifyIndex = activeIndex != current.activeIndex,
                notifyUsers = true,
            )
            true
        }

    fun removeUser(index: Int) {
        synchronized(stateLock) {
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
            writeUserSnapshot(userList)
            PreferenceUtils.putData(PreferenceKey.USER_ACTIVE_INDEX, activeIndex)
            updateState(users = userList, activeIndex = activeIndex, notifyIndex = true, notifyUsers = true)
            ThreadProvider.runOnSingleThread {
                AppDatabase.getInstance().userDao().removeUsers(user)
            }
        }
    }

    fun getUserList(): List<User> {
        return _accountState.value.users
    }

    fun clearUsersInMemory() {
        synchronized(stateLock) {
            activeUser = null
            updateState(users = emptyList(), activeIndex = 0, notifyUsers = true, notifyIndex = true)
        }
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
        synchronized(stateLock) {
            val current = _accountState.value
            val index = current.users.indexOfFirst { it.userId == uid }
            val user = current.users.getOrNull(index) ?: return
            if (user.avatarUrl == url) return
            // A drag or open account menu may still hold the previous snapshot.
            val updated = User(uid, user.nickName, user.cid).apply { avatarUrl = url }
            val users = current.users.toMutableList().apply { this[index] = updated }
            writeUserSnapshot(users)
            if (index == current.activeIndex) activeUser = updated
            updateState(users, current.activeIndex)
            ThreadProvider.runOnSingleThread {
                AppDatabase.getInstance().userDao().updateUsers(updated)
            }
        }
    }

}

internal object UserSnapshotCodec {
    private const val PREFIX = "v1:"

    fun encode(users: List<User>): String = buildString {
        append(PREFIX)
        append(users.size)
        append(';')
        for (user in users) {
            appendField(user.userId)
            appendField(user.nickName)
            appendField(user.cid)
            appendField(user.avatarUrl)
        }
    }

    fun decode(raw: String): List<User>? {
        if (!raw.startsWith(PREFIX)) return null
        val cursor = IntArray(1) { PREFIX.length }
        val count = readIntUntil(raw, cursor, ';') ?: return null
        if (count < 0) return null
        val users = ArrayList<User>(count)
        repeat(count) {
            val uid = readField(raw, cursor) ?: return null
            val nick = readField(raw, cursor)
            if (cursor[0] < 0) return null
            val cid = readField(raw, cursor)
            if (cursor[0] < 0) return null
            val avatar = readField(raw, cursor)
            if (cursor[0] < 0) return null
            users.add(
                User().apply {
                    mUserId = uid
                    mNickName = nick
                    mCid = cid
                    mAvatarUrl = avatar
                },
            )
        }
        return if (cursor[0] == raw.length) users else null
    }

    private fun StringBuilder.appendField(value: String?) {
        if (value == null) {
            append("-1;")
        } else {
            append(value.length)
            append(':')
            append(value)
            append(';')
        }
    }

    private fun readIntUntil(raw: String, cursor: IntArray, delimiter: Char): Int? {
        val start = cursor[0]
        if (start < 0 || start >= raw.length) return null
        val end = raw.indexOf(delimiter, start)
        if (end < 0) return null
        val parsed = raw.substring(start, end).toIntOrNull() ?: return null
        cursor[0] = end + 1
        return parsed
    }

    private fun readField(raw: String, cursor: IntArray): String? {
        val start = cursor[0]
        if (start < 0 || start >= raw.length) {
            cursor[0] = -1
            return null
        }
        if (raw.startsWith("-1;", start)) {
            cursor[0] = start + 3
            return null
        }
        val length = readIntUntil(raw, cursor, ':')
        if (length == null || length < 0 || cursor[0] + length >= raw.length) {
            cursor[0] = -1
            return null
        }
        val valueStart = cursor[0]
        val valueEnd = valueStart + length
        if (raw[valueEnd] != ';') {
            cursor[0] = -1
            return null
        }
        cursor[0] = valueEnd + 1
        return raw.substring(valueStart, valueEnd)
    }
}
