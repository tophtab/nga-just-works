package sp.phone.profile

import android.os.Handler
import android.os.Looper
import androidx.lifecycle.Observer
import com.justwent.androidnga.bu.UserManager as AccountUserManager
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.base.util.ContextUtils
import sp.phone.common.User
import sp.phone.http.bean.ProfileData
import sp.phone.util.StringUtils
import java.lang.ref.WeakReference
import java.util.Objects
import java.util.function.Consumer

/**
 * App-only login-generation adapter for ProfileActivity's cache. It observes account mutations even
 * between Activities, but never owns an Activity, stores profile data on disk, or logs credentials.
 * Account notifications precede UserManager's global cookie update, so requests wait for settlement.
 */
class ProfileDataCacheAccounts private constructor() {

    private val cache: ProfileDataCache = ProfileDataCache.getInstance()
    private val main = Handler(Looper.getMainLooper())
    private val listeners = ArrayList<WeakReference<Runnable>>()
    private val indexObserver = Observer<Int> { accountSignal(true) }
    private val usersObserver = Observer<List<User>> { accountSignal(false) }
    private val settle = Runnable { settleAccount() }
    private var snapshot: Snapshot
    private var heldSnapshot: Map<String, String> = HashMap()
    private var initializing: Boolean = true
    private var pending: Boolean = false

    init {
        snapshot = readSnapshot(true)
        syncHeldAccounts()
        cache.onAccountChanged(snapshot.origin, snapshot.uid, snapshot.cid)
        AccountUserManager.getActiveIndexLiveData().observeForever(indexObserver)
        AccountUserManager.getUserListLiveData().observeForever(usersObserver)
        initializing = false
    }

    fun addListener(listener: Runnable?) {
        if (listener != null) listeners.add(WeakReference(listener))
    }

    fun removeListener(listener: Runnable?) {
        listeners.removeIf { reference -> reference.get() == null || reference.get() === listener }
    }

    /** Recheck credentials, selection and origin before a cache hit, request or callback delivery. */
    val isReady: Boolean
        get() {
            if (pending) return false
            val heldChanged = syncHeldAccounts()
            val current = readSnapshot(true)
            if (!snapshot.sameSession(current)) {
                cache.invalidate(cache.login)
                accountSignal(true) // Even an unnotified global-cookie contradiction retires this login.
                return false
            }
            if (heldChanged) notifyListeners()
            return snapshot.coherent
        }

    val currentUser: User?
        get() = if (isReady) snapshot.user else null

    fun isSelfTarget(query: String?): Boolean {
        val current = currentUser
        return current != null && isTarget(query, current)
    }

    /** Route owned targets through the cache host, including non-selected held accounts. */
    fun isSelfTargetForRouting(query: String?): Boolean = getOwnedUid(query) != null

    fun getOwnedUid(query: String?): String? {
        val users: List<User?> = AccountUserManager.getUserListLiveData().value ?: return null
        for (user in users) {
            if (user != null && ProfileDataCache.validUid(user.userId) &&
                validSession(user.cid) && isTarget(query, user)
            ) {
                return user.userId
            }
        }
        return null
    }

    fun getHeldUser(uid: String?): User? {
        val users: List<User?> = AccountUserManager.getUserListLiveData().value ?: return null
        if (uid == null) return null
        for (user in users) {
            if (user != null && uid == user.userId && validSession(user.cid)) return user
        }
        return null
    }

    fun getOwnedIdentity(uid: String?): String? {
        val users: List<User?> = AccountUserManager.getUserListLiveData().value ?: return null
        val origin = ProfileDataCache.normalizeOrigin(Utils.getNGAHost()) ?: return null
        for (user in users) {
            if (user != null && uid != null && uid == user.userId && validSession(user.cid)) {
                return ProfileCacheStore.identityKey(origin, uid, user.cid)
            }
        }
        return null
    }

    fun restorePersistent(uid: String?, identity: String?, callback: Consumer<ProfileData?>?) {
        cache.restorePersistent(uid, identity) { data ->
            main.post { callback?.accept(data) }
        }
    }

    private fun syncHeldAccounts(): Boolean {
        val identities = HashMap<String, String>()
        val users: List<User?>? = AccountUserManager.getUserListLiveData().value
        val origin = ProfileDataCache.normalizeOrigin(Utils.getNGAHost())
        if (users != null && origin != null) {
            for (user in users) {
                if (user != null && ProfileDataCache.validUid(user.userId) && validSession(user.cid)) {
                    val key = ProfileCacheStore.identityKey(origin, user.userId, user.cid)
                    if (key != null) {
                        identities[user.userId] = key
                    }
                }
            }
        }
        val context = ContextUtils.getContext()
        val cacheDir = context?.cacheDir
        val changed = heldSnapshot != identities
        heldSnapshot = HashMap(identities)
        cache.syncHeldAccounts(cacheDir, identities)
        return changed
    }

    private fun accountSignal(selectionEvent: Boolean) {
        if (initializing) return // observeForever replay is not a new login.
        val heldChanged = syncHeldAccounts()
        val next = readSnapshot(false)
        if (!selectionEvent && snapshot.sameSession(next)) {
            if (heldChanged) notifyListeners()
            return
        }
        if (!selectionEvent && snapshot.user !== next.user && snapshot.uid != null &&
            snapshot.uid == next.uid && Objects.equals(snapshot.cid, next.cid)
        ) {
            cache.invalidateOwned(snapshot.uid, getOwnedIdentity(snapshot.uid))
        }
        main.removeCallbacks(settle)
        val alreadyPending = pending
        pending = true
        snapshot = next
        if (!alreadyPending) {
            cache.suspendSelection() // Retire old callbacks, preserve normal switch-back hits.
            notifyListeners()
        }
        main.post(settle)
    }

    private fun settleAccount() {
        if (!pending) return
        snapshot = readSnapshot(true)
        pending = false
        syncHeldAccounts()
        cache.onAccountChanged(snapshot.origin, snapshot.uid, snapshot.cid)
        notifyListeners()
    }

    private fun notifyListeners() {
        val current = ArrayList<Runnable>()
        val iterator = listeners.iterator()
        while (iterator.hasNext()) {
            val listener = iterator.next().get()
            if (listener == null) {
                iterator.remove()
            } else {
                current.add(listener)
            }
        }
        for (listener in current) listener.run()
    }

    /** Keep copies of login fields so in-place User mutation cannot evade the generation fence. */
    private class Snapshot(
        val origin: String?,
        val user: User?,
        val uid: String?,
        val cid: String?,
        val coherent: Boolean,
    ) {
        fun sameSession(other: Snapshot?): Boolean =
            other != null &&
                user === other.user &&
                coherent == other.coherent &&
                Objects.equals(origin, other.origin) &&
                Objects.equals(uid, other.uid) &&
                Objects.equals(cid, other.cid)
    }

    companion object {
        private var instance: ProfileDataCacheAccounts? = null

        @JvmStatic
        fun getInstance(): ProfileDataCacheAccounts =
            instance ?: ProfileDataCacheAccounts().also { instance = it }

        private fun isTarget(query: String?, current: User): Boolean {
            val name = current.nickName
            val encoded = if (name.isNullOrEmpty()) null else StringUtils.encodeUrl(name, "gbk")
            return ProfileDataCache.isSelfTarget(query, current.userId, encoded)
        }

        private fun readSnapshot(requireSettledCookie: Boolean): Snapshot {
            val index = AccountUserManager.getActiveIndexLiveData().value
            val list: List<User?>? = AccountUserManager.getUserListLiveData().value
            val selected = if (list != null && index != null && index >= 0 && index < list.size) {
                list[index]
            } else {
                null
            }
            val active = AccountUserManager.getActiveUser()
            val origin = Utils.getNGAHost()
            if (selected == null) return Snapshot(origin, null, null, null, active == null)
            val uid = selected.userId
            val cid = selected.cid
            val valid = ProfileDataCache.validUid(uid) && validSession(cid)
            val coherent = valid && (!requireSettledCookie || active === selected)
            return Snapshot(
                origin,
                if (coherent) selected else null,
                if (coherent) uid else null,
                if (coherent) cid else null,
                coherent,
            )
        }

        private fun validSession(value: String?): Boolean {
            if (value == null || value.isEmpty() || value.length > 512) return false
            for (i in 0 until value.length) {
                val c = value[i]
                if (c <= 0x20.toChar() || c >= 0x7f.toChar() ||
                    c == ';' || c == ',' || c == '"' || c == '\\'
                ) {
                    return false
                }
            }
            return true
        }
    }
}
