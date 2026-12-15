package gov.anzong.androidnga.activity.compose.drawer

import android.os.Handler
import android.os.Looper
import androidx.lifecycle.Observer
import com.justwent.androidnga.bu.UserManager
import sp.phone.common.User
import sp.phone.http.bean.ProfileData
import sp.phone.profile.ProfileCacheStore
import sp.phone.profile.ProfileDataCache
import sp.phone.profile.ProfileDataCacheAccounts

/** App-only bridge; both appearances share stable whitelisted summaries and login-generation fences. */
internal object MiuixMyProfileAccountCache {
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private val cache = MiuixMyProfileCache(
        onInvalidated = { uid ->
            val bridge = ProfileDataCacheAccounts.getInstance()
            ProfileDataCache.getInstance().invalidateOwned(uid, bridge.getOwnedIdentity(uid))
        },
        readOrigin = { ProfileDataCache.normalizeOrigin(gov.anzong.androidnga.Utils.getNGAHost()) },
    )
    private var observing = false
    private val userObserver = Observer<List<User>> { sync() }
    private val indexObserver = Observer<Int> { sync() }
    private val clearMemory = Runnable { cache.clearSnapshots() }
    private val invalidateSnapshots = Runnable { main.post(clearMemory) }

    fun shared(): MiuixMyProfileCache {
        if (!observing) {
            observing = true
            val bridge = ProfileDataCacheAccounts.getInstance()
            ProfileDataCache.getInstance().addInvalidationListener(invalidateSnapshots)
            ProfileCacheStore.registerMemoryClearer(clearMemory)
            UserManager.getUserListLiveData().observeForever(userObserver)
            UserManager.getActiveIndexLiveData().observeForever(indexObserver)
            sync()
        }
        return cache
    }

    fun currentOwner(): MiuixMyProfileOwner? = MiuixMyProfileOwner.selected(
        UserManager.getUserListLiveData().value.orEmpty(), UserManager.getActiveIndexLiveData().value,
    )?.toMiuixProfileOwner()

    fun memoryOwned(owner: MiuixMyProfileOwner): ProfileData? {
        if (!owner.sameSession(currentOwner()) || !ProfileDataCacheAccounts.getInstance().isReady) return null
        val profiles = ProfileDataCache.getInstance()
        return profiles.get(profiles.login, owner.uid)
    }

    /** Requires the manager-selected owner: no global cookie is used to fetch another held account. */
    fun restorePersistent(owner: MiuixMyProfileOwner, callback: (ProfileData?) -> Unit): MiuixMyProfileCancel {
        val bridge = ProfileDataCacheAccounts.getInstance()
        if (!bridge.isReady || !owner.sameSession(currentOwner())) {
            callback(null)
            return MiuixMyProfileCancel {}
        }
        val identity = bridge.getOwnedIdentity(owner.uid)
        var cancelled = false
        bridge.restorePersistent(owner.uid, identity) { data ->
            if (!cancelled) callback(data?.takeIf { owner.sameSession(currentOwner()) && bridge.isReady })
        }
        return MiuixMyProfileCancel { cancelled = true }
    }

    fun persistRequest(): ProfileDataCache.Request? {
        val bridge = ProfileDataCacheAccounts.getInstance()
        val login = ProfileDataCache.getInstance().login ?: return null
        return if (bridge.isReady) ProfileDataCache.getInstance().beginRequest("uid=${login.uid}", true) else null
    }

    fun persist(request: ProfileDataCache.Request?, data: ProfileData): Boolean =
        request != null && ProfileDataCache.getInstance().put(request, data)

    private fun sync() {
        cache.retainAccounts(UserManager.getUserListLiveData().value.orEmpty().mapNotNull { it.toMiuixProfileOwner() })
        cache.select(currentOwner())
    }
}
