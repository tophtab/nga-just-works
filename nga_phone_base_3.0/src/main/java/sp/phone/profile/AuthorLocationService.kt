package sp.phone.profile

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import com.justwent.androidnga.bu.UserManager
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.common.util.ForumUtils
import sp.phone.http.bean.ThreadData
import sp.phone.mvp.model.thread.ArticleRowPresentation
import java.io.File
import java.lang.ref.WeakReference
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

interface AuthorLocationClient {
    fun openOwner(): AuthorLocationOwner
    fun now(): Long = System.currentTimeMillis()
}

interface AuthorLocationOwner : AutoCloseable {
    fun setForeground(foreground: Boolean)
    fun bindPage(onSnapshot: (AuthorLocationRepository.Snapshot) -> Unit): AuthorLocationPageHandle
    fun synchronizeSession()
    override fun close()
}

interface AuthorLocationPageHandle : AutoCloseable {
    fun deliver(data: ThreadData?, online: Boolean)
    fun replay()
    override fun close()
}

/** View-owned metadata delivery, independent of Android scheduling and lifecycle classes. */
internal class AuthorLocationPage(
    private val repository: AuthorLocationRepository,
    private val whenSessionSettled: Executor,
    private val sessionSignal: () -> Long,
    private val display: (Delivery) -> Unit,
    private val threadOwner: AuthorLocationRepository.Owner? = null,
) : AutoCloseable {

    data class Delivery(
        val generation: Long,
        val snapshot: AuthorLocationRepository.Snapshot,
    )

    private var subscription: AuthorLocationRepository.Subscription? = null
    private var lastDeliveredData: ThreadData? = null
    private var latest: Delivery? = null
    private var pendingSequence: Long = 0L
    private var generation: Long = 0L
    private var closed: Boolean = false

    fun deliver(data: ThreadData?, online: Boolean) {
        if (closed) return
        if (data != null && data === lastDeliveredData) {
            // READY replay retains the original online/cache-only intent, even while pending.
            replay()
            return
        }
        lastDeliveredData = data
        val sequence = ++pendingSequence
        if (data == null) {
            clear()
            return
        }
        val signal = sessionSignal()
        val authors = AuthorLocationService.extractAuthorIds(data)
        // Keep the active consumer alive so invalidation still publishes before handoff.
        val owner = WeakReference(this)
        whenSessionSettled.execute {
            owner.get()?.replace(sequence, signal, authors, online)
        }
    }

    private fun replace(sequence: Long, signal: Long, authors: Set<Int>, online: Boolean) {
        if (closed || pendingSequence != sequence) return
        if (sessionSignal() != signal) {
            clear()
            return
        }
        val version = ++generation
        val previous = subscription
        subscription = null
        val replacement = repository.subscribe(
            authors = authors,
            online = online,
            owner = threadOwner,
            listener = DeliverySink(this, version, previous),
            onRegistered = { registered ->
                if (!closed && generation == version) subscription = registered else registered.close()
            },
        )
        if (closed || generation != version) replacement.close()
    }

    fun replay() {
        val current = latest
        if (isCurrent(current)) display(current!!)
    }

    fun isCurrent(delivery: Delivery?): Boolean =
        !closed && delivery != null && delivery.generation == generation

    private fun accept(version: Long, snapshot: AuthorLocationRepository.Snapshot) {
        if (!closed && generation == version) {
            val delivery = Delivery(version, snapshot)
            latest = delivery
            display(delivery)
        }
    }

    private fun clear() {
        generation++
        closeSubscription()
        accept(generation, AuthorLocationRepository.Snapshot.empty())
    }

    private fun closeSubscription() {
        subscription?.close()
        subscription = null
    }

    override fun close() {
        closed = true
        lastDeliveredData = null
        latest = null
        pendingSequence++
        generation++
        closeSubscription()
    }

    /** The app repository must not retain a page or its view callback. */
    private class DeliverySink(
        owner: AuthorLocationPage,
        private val generation: Long,
        private var previous: AuthorLocationRepository.Subscription?,
    ) : (AuthorLocationRepository.Snapshot) -> Unit {
        private val ownerRef = WeakReference(owner)

        override fun invoke(snapshot: AuthorLocationRepository.Snapshot) {
            // Retire old consumer synchronously during handoff so removed authors cannot start.
            previous?.close()
            previous = null
            ownerRef.get()?.accept(generation, snapshot)
        }
    }
}

/** App-scoped cache/transport with view-scoped, lifecycle-aware delivery. */
class AuthorLocationService private constructor(context: Context) {

    private val main = Handler(Looper.getMainLooper())
    private val disk: ExecutorService = Executors.newSingleThreadExecutor()
    private val repository: AuthorLocationRepository
    private val awaitingSession = ArrayList<Runnable>()
    private val preferences: SharedPreferences
    // SharedPreferences keeps listeners weakly; keep this app-only listener alive.
    private val preferenceListener: SharedPreferences.OnSharedPreferenceChangeListener
    @Suppress("unused")
    private val activeIndexSubscription: UserManager.Subscription
    @Suppress("unused")
    private val userListSubscription: UserManager.Subscription
    private var sessionPending: Boolean = false
    private var sessionSignal: Long = 0L

    init {
        val app = context.applicationContext
        preferences = app.getSharedPreferences(PreferenceKey.PERFERENCE, Context.MODE_PRIVATE)
        // Initializes the established browser compatibility UA, without issuing a request.
        RetrofitHelper.getInstance()
        val store = AuthorLocationStore(File(app.cacheDir, "author-locations-v1.json"))
        repository = AuthorLocationRepository(
            transport = ProfileLocationTransport(),
            clock = System::currentTimeMillis,
            elapsedClock = SystemClock::elapsedRealtime,
            sessionSource = ::captureSession,
            completionExecutor = Executor { main.post(it) },
            scheduler = AuthorLocationRepository.Scheduler { action, delayMillis ->
                main.postDelayed(action, delayMillis)
                AuthorLocationRepository.Cancellation { main.removeCallbacks(action) }
            },
            persist = { entries -> disk.execute { store.write(entries) } },
        )
        preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (PreferenceKey.KEY_NGA_DOMAIN == key || PreferenceKey.USER_AGENT == key) {
                runOnMain(::invalidateAccountSignal)
            }
        }
        preferences.registerOnSharedPreferenceChangeListener(preferenceListener)
        activeIndexSubscription = UserManager.observeActiveIndex { runOnMain(::invalidateAccountSignal) }
        userListSubscription = UserManager.observeUserList { runOnMain(::invalidateAccountSignal) }
        disk.execute {
            val entries = store.read()
            main.post { repository.restore(entries) }
        }
    }

    fun openOwner(): AuthorLocationOwner = ServiceOwner()

    private fun runOnMain(action: () -> Unit) {
        if (Looper.myLooper() === Looper.getMainLooper()) action() else main.post(action)
    }

    private fun invalidateAccountSignal() {
        // UserManager may emit the index before updating the selected account. Stop old work
        // immediately, then read settled values on the next main-loop turn.
        repository.invalidateSession()
        sessionSignal++
        if (sessionPending) return
        sessionPending = true
        main.post {
            sessionPending = false
            repository.synchronizeSession()
            val ready = awaitingSession.toList()
            awaitingSession.clear()
            ready.forEach(Runnable::run)
        }
    }

    private fun captureSession(): ProfileSession? {
        if (sessionPending) return null
        val users = UserManager.getUserList()
        val index = UserManager.getActiveIndex()
        var uid: String? = null
        var cid: String? = null
        if (users.isNotEmpty()) {
            val user = users.getOrNull(index) ?: return null
            uid = user.userId
            cid = user.cid
        }
        val ua = preferences.getString(PreferenceKey.USER_AGENT, RetrofitHelper.getInstance().userAgent)
        return try {
            ProfileSession.create(ForumUtils.getAvailableDomain(), uid, cid, ua)
        } catch (_: RuntimeException) {
            null
        }
    }

    private fun whenSessionSettled(action: Runnable) {
        main.post {
            if (sessionPending) awaitingSession.add(action) else action.run()
        }
    }

    private inner class ServiceOwner : AuthorLocationOwner {
        private val owner: AuthorLocationRepository.Owner = repository.createOwner()

        override fun setForeground(foreground: Boolean) = runOnMain { owner.setForeground(foreground) }

        override fun bindPage(onSnapshot: (AuthorLocationRepository.Snapshot) -> Unit): AuthorLocationPageHandle {
            lateinit var page: AuthorLocationPage
            page = AuthorLocationPage(
                repository = repository,
                whenSessionSettled = Executor(::whenSessionSettled),
                sessionSignal = { sessionSignal },
                display = { delivery -> if (page.isCurrent(delivery)) onSnapshot(delivery.snapshot) },
                threadOwner = owner,
            )
            return object : AuthorLocationPageHandle {
                override fun deliver(data: ThreadData?, online: Boolean) = runOnMain { page.deliver(data, online) }
                override fun replay() = runOnMain { page.replay() }
                override fun close() = runOnMain { page.close() }
            }
        }

        override fun synchronizeSession() = runOnMain { repository.synchronizeSession() }

        override fun close() = runOnMain { owner.close() }
    }

    companion object {
        @Volatile
        private var instance: AuthorLocationService? = null

        fun get(context: Context): AuthorLocationService =
            instance ?: synchronized(this) {
                instance ?: AuthorLocationService(context).also { instance = it }
            }

        /** Copies all eligible delivered authors, including floors that have never rendered. */
        fun extractAuthorIds(page: ThreadData?): Set<Int> {
            val rows = page?.rowList ?: return emptySet()
            val authors = LinkedHashSet<Int>()
            for (row in rows) {
                if (ArticleRowPresentation.hasUser(row)) authors.add(row.authorid)
            }
            return authors
        }

        val defaultClient: AuthorLocationClient = object : AuthorLocationClient {
            override fun openOwner(): AuthorLocationOwner {
                val ctx = runCatching { ContextUtils.getContext() }.getOrNull() ?: return NoopOwner
                return get(ctx).openOwner()
            }
        }

        internal fun clientFor(
            repository: AuthorLocationRepository,
            clock: () -> Long = System::currentTimeMillis,
            whenSessionSettled: Executor = Executor { it.run() },
            sessionSignal: () -> Long = { 0L },
        ): AuthorLocationClient = object : AuthorLocationClient {
            override fun now(): Long = clock()
            override fun openOwner(): AuthorLocationOwner = object : AuthorLocationOwner {
                private val owner = repository.createOwner()
                override fun setForeground(foreground: Boolean) = owner.setForeground(foreground)
                override fun synchronizeSession() = repository.synchronizeSession()
                override fun close() = owner.close()
                override fun bindPage(onSnapshot: (AuthorLocationRepository.Snapshot) -> Unit): AuthorLocationPageHandle {
                    lateinit var page: AuthorLocationPage
                    page = AuthorLocationPage(
                        repository = repository,
                        whenSessionSettled = whenSessionSettled,
                        sessionSignal = sessionSignal,
                        display = { delivery -> if (page.isCurrent(delivery)) onSnapshot(delivery.snapshot) },
                        threadOwner = owner,
                    )
                    return object : AuthorLocationPageHandle {
                        override fun deliver(data: ThreadData?, online: Boolean) = page.deliver(data, online)
                        override fun replay() = page.replay()
                        override fun close() = page.close()
                    }
                }
            }
        }

        private object NoopOwner : AuthorLocationOwner {
            private val noopPage = object : AuthorLocationPageHandle {
                override fun deliver(data: ThreadData?, online: Boolean) = Unit
                override fun replay() = Unit
                override fun close() = Unit
            }
            override fun setForeground(foreground: Boolean) = Unit
            override fun bindPage(onSnapshot: (AuthorLocationRepository.Snapshot) -> Unit): AuthorLocationPageHandle = noopPage
            override fun synchronizeSession() = Unit
            override fun close() = Unit
        }
    }
}
