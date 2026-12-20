package sp.phone.profile

import java.util.Collections
import java.util.concurrent.Executor
import java.util.concurrent.ThreadLocalRandom
import java.util.function.Consumer
import java.util.function.LongSupplier
import java.util.function.Supplier

/**
 * Shared per-author work, driven by actual page deliveries. Methods and dispatched completions
 * run on one owner executor (the Android main thread in production); disk and network I/O do not.
 */
class AuthorLocationRepository @JvmOverloads constructor(
    private val transport: Transport,
    private val clock: LongSupplier,
    private val elapsedClock: LongSupplier,
    private val sessionSource: Supplier<ProfileSession?>,
    private val completionExecutor: Executor,
    private val scheduler: Scheduler,
    private val persist: Consumer<List<AuthorLocationCache.Entry>>,
    private val interval: LongSupplier = LongSupplier {
        ThreadLocalRandom.current().nextLong(200, 501)
    },
) {

    /** One thread/Activity owns all of its pages, including offscreen prefetch. */
    inner class Owner : AutoCloseable {
        internal var foreground: Boolean = false
        internal var closed: Boolean = false

        fun setForeground(foreground: Boolean) {
            if (closed || this.foreground == foreground) return
            this.foreground = foreground
            pruneQueue()
            if (foreground) {
                var onlineDemand = false
                for (subscription in ArrayList(subscriptions)) {
                    if (subscription.owner === this && subscription.online && subscription.isActive()) {
                        for (author in subscription.authors) {
                            onlineDemand = onlineDemand or subscription.needs(author, true)
                        }
                        enqueueMissing(subscription)
                    }
                }
                if (onlineDemand) dispatch()
            }
        }

        override fun close() {
            closed = true
            foreground = false
            for (subscription in ArrayList(subscriptions)) {
                if (subscription.owner === this) subscription.close()
            }
        }
    }

    fun createOwner(): Owner = Owner()

    fun interface Cancellation {
        fun cancel()
    }

    fun interface Transport {
        fun fetch(
            session: ProfileSession?,
            author: Int,
            callback: Consumer<ProfileLocationResult>,
        ): Cancellation?
    }

    /** Delayed actions run on the same owner executor as repository methods. */
    fun interface Scheduler {
        fun schedule(action: Runnable, delayMillis: Long): Cancellation?
    }

    internal class Epoch {
        var valid: Boolean = true
    }

    class Snapshot internal constructor(
        private val epoch: Epoch,
        entries: Map<Int, AuthorLocationCache.Entry>,
    ) {
        private val entries: Map<Int, AuthorLocationCache.Entry> =
            Collections.unmodifiableMap(entries)

        fun location(author: Int, now: Long): String? {
            val entry = entries[author]
            return if (epoch.valid && entry != null && entry.isFresh(now)) entry.location else null
        }

        companion object {
            @JvmStatic
            fun empty(): Snapshot = Snapshot(Epoch(), Collections.emptyMap())
        }
    }

    inner class Subscription internal constructor(
        authors: Collection<Int?>,
        internal val online: Boolean,
        internal val owner: Owner?,
        internal var listener: Consumer<Snapshot>?,
    ) : AutoCloseable {
        internal val authors: Set<Int>
        internal val finished = LinkedHashSet<Int>()
        private val epoch: Epoch = currentEpoch

        init {
            val eligible = LinkedHashSet<Int>()
            for (author in authors) {
                if (author != null && author > 0) {
                    eligible.add(author)
                }
            }
            this.authors = Collections.unmodifiableSet(eligible)
        }

        internal fun isActive(): Boolean =
            listener != null && epoch === currentEpoch && epoch.valid

        internal fun needs(author: Int, foregroundOnly: Boolean): Boolean =
            isActive() && online && authors.contains(author) && !finished.contains(author) &&
                (owner == null || (!owner.closed && (!foregroundOnly || owner.foreground)))

        internal fun publish() {
            if (!isActive()) {
                return
            }
            val found = LinkedHashMap<Int, AuthorLocationCache.Entry>()
            val activeSession = session
            if (activeSession != null) {
                val now = clock.asLong
                for (author in authors) {
                    val entry = cache.get(AuthorLocationCache.Key(activeSession, author), now)
                    if (entry != null && entry.kind == AuthorLocationCache.Kind.OBSERVATION) {
                        found[author] = entry
                    }
                }
            }
            listener?.accept(Snapshot(epoch, found))
        }

        override fun close() {
            listener = null
            subscriptions.remove(this)
            pruneQueue()
        }
    }

    private class Job(
        val key: AuthorLocationCache.Key,
        val session: ProfileSession,
        val epoch: Epoch,
    ) {
        var cancellation: Cancellation? = null
        var cancelled: Boolean = false
        var networkFailures: Int = 0
    }

    private inner class DispatchWakeup : Runnable {
        var cancellation: Cancellation? = null

        override fun run() {
            if (wakeup !== this) {
                return
            }
            wakeup = null
            dispatch()
        }
    }

    private val cache = AuthorLocationCache()
    private val subscriptions = LinkedHashSet<Subscription>()
    private val queue = LinkedHashMap<AuthorLocationCache.Key, Job>()
    private val rounds = LinkedHashMap<AuthorLocationCache.Key, Job>()
    private val rejectedSessions = LinkedHashSet<ProfileSession>()
    private var session: ProfileSession? = null
    private var currentEpoch = Epoch()
    private var inFlight: Job? = null
    private var wakeup: DispatchWakeup? = null
    private var nextRequestAt: Long = 0
    private var loaded: Boolean = false

    fun restore(entries: List<AuthorLocationCache.Entry>) {
        if (loaded) {
            return
        }
        cache.restore(entries, clock.asLong)
        loaded = true
        synchronizeSession()
        for (subscription in ArrayList(subscriptions)) {
            subscription.publish()
            enqueueMissing(subscription)
        }
        dispatch()
    }

    /** Cache-only readers register the same way but can never create a profile request. */
    fun subscribe(
        authors: Collection<Int?>,
        online: Boolean,
        listener: Consumer<Snapshot>,
    ): Subscription = subscribe(authors, online, listener) { }

    /** A page owns its handle before synchronous publication can close or reset that page. */
    fun subscribe(
        authors: Collection<Int?>,
        online: Boolean,
        listener: Consumer<Snapshot>,
        onRegistered: Consumer<Subscription>,
    ): Subscription = subscribe(authors, online, null, listener, onRegistered)

    fun subscribe(
        authors: Collection<Int?>,
        online: Boolean,
        owner: Owner?,
        listener: Consumer<Snapshot>,
        onRegistered: Consumer<Subscription>,
    ): Subscription {
        synchronizeSession()
        val subscription = Subscription(authors, online, owner, listener)
        subscriptions.add(subscription)
        onRegistered.accept(subscription)
        subscription.publish()
        if (loaded && online && subscription.isActive()) {
            enqueueMissing(subscription)
            if (owner == null || (owner.foreground && !owner.closed)) dispatch()
        }
        return subscription
    }

    /** Called synchronously on an account signal, before its values are safe to capture. */
    fun invalidateSession() {
        currentEpoch.valid = false
        queue.clear()
        rounds.clear()
        cancelWakeup()
        for (subscription in ArrayList(subscriptions)) {
            subscription.listener?.accept(Snapshot.empty())
            subscription.listener = null
        }
        subscriptions.clear()
        session = null
        currentEpoch = Epoch()
        // Keep the physical slot until cancellation has delivered its terminal callback.
        inFlight?.cancellation?.cancel()
    }

    fun synchronizeSession() {
        val latest = sessionSource.get()
        if (if (session == null) latest != null else session != latest) {
            invalidateSession()
            session = latest
        }
    }

    private fun enqueueMissing(subscription: Subscription) {
        val activeSession = session
        if (!subscription.isActive() || !subscription.online || activeSession == null ||
            rejectedSessions.contains(activeSession)
        ) {
            return
        }
        val now = clock.asLong
        for (author in subscription.authors) {
            val key = AuthorLocationCache.Key(activeSession, author)
            val cached = cache.get(key, now)
            // A cache-satisfied demand is complete. Resuming it after TTL/cooldown expiry
            // is not a new online delivery and must not create another lookup.
            if (cached != null) {
                subscription.finished.add(author)
            }
            val currentInFlight = inFlight
            if (!subscription.needs(author, true) || cached != null || queue.containsKey(key) ||
                (currentInFlight != null && !currentInFlight.cancelled &&
                    currentInFlight.epoch === currentEpoch && currentInFlight.key == key)
            ) {
                continue
            }
            var job = rounds[key]
            if (job == null) {
                job = Job(key, activeSession, currentEpoch)
                rounds[key] = job
            }
            queue[key] = job
        }
    }

    private fun needed(author: Int, foregroundOnly: Boolean): Boolean {
        for (subscription in subscriptions) {
            if (subscription.needs(author, foregroundOnly)) return true
        }
        return false
    }

    private fun pruneQueue() {
        queue.entries.removeIf { !needed(it.key.author, true) }
        rounds.entries.removeIf { !needed(it.key.author, false) }
        val currentInFlight = inFlight
        if (currentInFlight != null && currentInFlight.epoch === currentEpoch &&
            !needed(currentInFlight.key.author, true) && !currentInFlight.cancelled
        ) {
            currentInFlight.cancelled = true
            currentInFlight.cancellation?.cancel()
        }
        if (queue.isEmpty()) cancelWakeup()
    }

    private fun cancelWakeup() {
        val pending = wakeup
        if (pending != null) {
            wakeup = null
            pending.cancellation?.cancel()
        }
    }

    private fun dispatch() {
        synchronizeSession()
        val activeSession = session
        if (!loaded || inFlight != null || activeSession == null ||
            rejectedSessions.contains(activeSession) ||
            cache.isPaused(activeSession, clock.asLong)
        ) {
            cancelWakeup()
            return
        }
        pruneQueue()
        while (queue.isNotEmpty()) {
            val key = queue.keys.iterator().next()
            val job = queue[key]!!
            if (job.epoch !== currentEpoch || cache.get(key, clock.asLong) != null) {
                queue.remove(key)
                continue
            }
            val delay = nextRequestAt - elapsedClock.asLong
            if (delay > 0) {
                if (wakeup == null) {
                    val pending = DispatchWakeup()
                    wakeup = pending
                    pending.cancellation = scheduler.schedule(pending, delay)
                }
                return
            }
            cancelWakeup()
            queue.remove(key)
            inFlight = job
            job.cancelled = false
            job.cancellation = null
            try {
                job.cancellation = transport.fetch(job.session, key.author) { result ->
                    completionExecutor.execute { complete(job, result) }
                }
                // A transport may reenter owner/session state before returning its handle.
                // Cancel that handle only while this physical request still owns the slot;
                // a synchronous terminal callback may already have released it.
                if (inFlight === job && (job.cancelled || job.epoch !== currentEpoch)) {
                    job.cancellation?.cancel()
                }
            } catch (_: RuntimeException) {
                completionExecutor.execute { complete(job, ProfileLocationResult.failure()) }
            }
            return
        }
        cancelWakeup()
    }

    private fun complete(job: Job, result: ProfileLocationResult) {
        if (inFlight !== job) {
            return
        }
        inFlight = null
        // Keep the full pacing interval after every physical call, including failure/cancellation.
        // This app-wide deadline survives page and account changes; wall-clock edits cannot
        // shorten it. Waiting after completion also avoids bursts after a slow connection.
        val gap = maxOf(200L, minOf(500L, interval.asLong))
        nextRequestAt = AuthorLocationCache.addTime(elapsedClock.asLong, gap)
        val now = clock.asLong
        // A response can already be queued here when a UI/account signal invalidates its
        // consumers. Server stops still belong to the captured scope/session, not that UI epoch.
        if (result.kind == ProfileLocationResult.Kind.RATE_LIMIT) {
            cache.pause(job.session, now, result.retryAt)
            persist.accept(cache.snapshot())
        } else if (result.kind == ProfileLocationResult.Kind.SESSION_REJECTED) {
            rejectedSessions.add(job.session)
        }
        synchronizeSession()
        val activeSession = session
        if (activeSession != null && rejectedSessions.contains(activeSession)) {
            queue.clear()
        }
        if (job.epoch !== currentEpoch || !job.epoch.valid) {
            dispatch()
            return
        }
        if (job.cancelled) {
            // Cancellation neither consumes an attempt nor populates the author cache.
            // A resume may already have queued this same round while the slot was held.
            for (subscription in ArrayList(subscriptions)) enqueueMissing(subscription)
            dispatch()
            return
        }
        when (result.kind) {
            ProfileLocationResult.Kind.SUCCESS -> cache.observe(job.key, result.location, now)
            ProfileLocationResult.Kind.FAILURE -> cache.fail(job.key, now)
            ProfileLocationResult.Kind.NETWORK_FAILURE -> {
                job.networkFailures++
                if (job.networkFailures < 2) {
                    if (needed(job.key.author, true)) queue[job.key] = job
                } else {
                    cache.failNetwork(job.key, now)
                }
            }
            ProfileLocationResult.Kind.RATE_LIMIT,
            ProfileLocationResult.Kind.SESSION_REJECTED,
            -> Unit
        }
        if (result.kind != ProfileLocationResult.Kind.NETWORK_FAILURE || job.networkFailures >= 2) {
            rounds.remove(job.key)
            for (subscription in subscriptions) {
                if (subscription.online && subscription.authors.contains(job.key.author)) {
                    subscription.finished.add(job.key.author)
                }
            }
        }
        if (result.kind == ProfileLocationResult.Kind.SUCCESS ||
            result.kind == ProfileLocationResult.Kind.FAILURE ||
            (result.kind == ProfileLocationResult.Kind.NETWORK_FAILURE && job.networkFailures >= 2)
        ) {
            persist.accept(cache.snapshot())
        }
        for (subscription in ArrayList(subscriptions)) {
            if (subscription.authors.contains(job.key.author)) {
                subscription.publish()
            }
        }
        // Only pending online work gets a wakeup; cache expiry and server pauses never poll.
        dispatch()
    }
}
