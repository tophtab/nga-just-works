package sp.phone.profile

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import com.justwent.androidnga.bu.UserManager as AccountUserManager
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.common.util.ForumUtils
import sp.phone.common.User
import sp.phone.http.bean.ThreadData
import java.io.File
import java.util.WeakHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.function.Consumer
import java.util.function.LongSupplier
import java.util.function.Supplier

/** App-scoped cache/transport with view-scoped, lifecycle-aware delivery. */
class AuthorLocationService private constructor(context: Context) {

    private val main = Handler(Looper.getMainLooper())
    private val disk: ExecutorService = Executors.newSingleThreadExecutor()
    private val repository: AuthorLocationRepository
    private val awaitingSession = ArrayList<Runnable>()
    private val preferences: SharedPreferences
    // SharedPreferences keeps listeners weakly; keep this app-only listener alive.
    private val preferenceListener: SharedPreferences.OnSharedPreferenceChangeListener
    private val threadOwners = WeakHashMap<LifecycleOwner, AuthorLocationRepository.Owner>()
    private var sessionPending: Boolean = false
    private var sessionSignal: Long = 0

    init {
        val app = context.applicationContext
        preferences = app.getSharedPreferences(PreferenceKey.PERFERENCE, Context.MODE_PRIVATE)
        // Initializes the established browser compatibility UA, without issuing a request.
        RetrofitHelper.getInstance()
        val store = AuthorLocationStore(File(app.cacheDir, "author-locations-v1.json"))
        repository = AuthorLocationRepository(
            ProfileLocationTransport(LongSupplier { System.currentTimeMillis() }),
            LongSupplier { System.currentTimeMillis() },
            LongSupplier { SystemClock.elapsedRealtime() },
            Supplier { captureSession() },
            { action -> main.post(action) },
            AuthorLocationRepository.Scheduler { action, delayMillis ->
                main.postDelayed(action, delayMillis)
                AuthorLocationRepository.Cancellation { main.removeCallbacks(action) }
            },
            Consumer { entries -> disk.execute { store.write(entries) } },
        )
        preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (PreferenceKey.KEY_NGA_DOMAIN == key || PreferenceKey.USER_AGENT == key) {
                invalidateAccountSignal()
            }
        }
        preferences.registerOnSharedPreferenceChangeListener(preferenceListener)
        disk.execute {
            val entries = store.read()
            main.post { repository.restore(entries) }
        }
    }

    private fun threadOwner(lifecycleOwner: LifecycleOwner): AuthorLocationRepository.Owner {
        val existing = threadOwners[lifecycleOwner]
        if (existing != null) return existing
        val owner = repository.createOwner()
        threadOwners[lifecycleOwner] = owner
        lifecycleOwner.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onResume(source: LifecycleOwner) {
                owner.setForeground(true)
            }

            override fun onPause(source: LifecycleOwner) {
                owner.setForeground(false)
            }

            override fun onDestroy(source: LifecycleOwner) {
                owner.close()
                threadOwners.remove(source)
            }
        })
        owner.setForeground(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        return owner
    }

    private fun observeAccount(owner: LifecycleOwner) {
        // Opening a new page schedules a deferred consistency check, so opening a new page
        // never restarts other pages' work.
        main.post { repository.synchronizeSession() }
        AccountUserManager.observeAccountChanges(
            owner = owner,
            onActiveIndexChanged = { invalidateAccountSignal() },
            onUserListChanged = { invalidateAccountSignal() },
        )
    }

    private fun invalidateAccountSignal() {
        // UserManager emits the index before assigning the selected account. Stop old work
        // immediately, then read the settled values on the next main-loop turn.
        repository.invalidateSession()
        sessionSignal++
        if (sessionPending) {
            return
        }
        sessionPending = true
        main.post {
            sessionPending = false
            repository.synchronizeSession()
            val ready = ArrayList(awaitingSession)
            awaitingSession.clear()
            for (action in ready) {
                action.run()
            }
        }
    }

    private fun captureSession(): ProfileSession? {
        if (sessionPending) {
            return null
        }
        val users: List<User?> = AccountUserManager.getUserList()
        val index = AccountUserManager.getActiveIndex()
        var uid: String? = null
        var cid: String? = null
        if (users.isNotEmpty()) {
            if (index < 0 || index >= users.size) {
                return null
            }
            // removeUser can leave getActiveUser stale even after its callbacks. The settled
            // list/index select the viewing account, and copies also catch same-UID re-login.
            val user = users[index] ?: return null
            uid = user.userId
            cid = user.cid
        }
        val ua = preferences.getString(
            PreferenceKey.USER_AGENT,
            RetrofitHelper.getInstance().userAgent,
        )
        return try {
            ProfileSession.create(ForumUtils.getAvailableDomain(), uid, cid, ua)
        } catch (_: RuntimeException) {
            // Invalid legacy domain preferences disable this supplemental operation only.
            null
        }
    }

    private fun whenSessionSettled(action: Runnable) {
        main.post {
            if (sessionPending) {
                awaitingSession.add(action)
            } else {
                action.run()
            }
        }
    }

    class Page internal constructor(
        private val service: AuthorLocationService,
        threadOwner: AuthorLocationRepository.Owner,
    ) : DefaultLifecycleObserver, AutoCloseable {
        private var deliveryOwner: LifecycleOwner? = null
        private var onDelivery: ((AuthorLocationPage.Delivery) -> Unit)? = null
        private var pendingDelivery: AuthorLocationPage.Delivery? = null
        private var closed = false
        internal val controller = AuthorLocationPage(
            service.repository,
            { action -> service.whenSessionSettled(action) },
            LongSupplier { service.sessionSignal },
            Consumer { delivery -> dispatchDelivery(delivery) },
            threadOwner,
        )

        internal fun observeUpdates(
            owner: LifecycleOwner,
            listener: (AuthorLocationPage.Delivery) -> Unit,
        ) {
            deliveryOwner = owner
            onDelivery = listener
        }

        private fun dispatchDelivery(delivery: AuthorLocationPage.Delivery) {
            if (closed) return
            val owner = deliveryOwner ?: return
            if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                pendingDelivery = null
                onDelivery?.invoke(delivery)
            } else {
                pendingDelivery = delivery
            }
        }

        /** Accepts fresh page data; READY replays only restore the current metadata. */
        fun deliver(data: ThreadData?, online: Boolean) {
            controller.deliver(data, online)
        }

        override fun onStart(owner: LifecycleOwner) {
            service.repository.synchronizeSession()
            val pending = pendingDelivery
            pendingDelivery = null
            if (!closed && pending != null) {
                onDelivery?.invoke(pending)
            }
            // Re-evaluate expiry after a long stop without turning a revisit into network work.
            controller.replay()
        }

        override fun onDestroy(owner: LifecycleOwner) {
            close()
        }

        override fun close() {
            if (closed) return
            closed = true
            pendingDelivery = null
            onDelivery = null
            deliveryOwner = null
            controller.close()
        }
    }

    companion object {
        private var instance: AuthorLocationService? = null

        private fun get(context: Context): AuthorLocationService =
            instance ?: AuthorLocationService(context).also { instance = it }

        @JvmStatic
        fun bind(
            context: Context,
            threadOwner: LifecycleOwner,
            owner: LifecycleOwner,
            display: Consumer<AuthorLocationRepository.Snapshot>,
        ): Page {
            val service = get(context)
            val page = Page(service, service.threadOwner(threadOwner))
            page.observeUpdates(owner) { delivery ->
                if (page.controller.isCurrent(delivery)) {
                    display.accept(delivery.snapshot)
                }
            }
            owner.lifecycle.addObserver(page)
            service.observeAccount(owner)
            return page
        }
    }
}
