package sp.phone.profile

import java.util.concurrent.Executor
import java.util.concurrent.ThreadLocalRandom

/**
 * Shared per-author work, driven by actual page deliveries. Methods and dispatched completions
 * run on one owner executor (the Android main thread in production); disk and network I/O do not.
 */
class AuthorLocationRepository(
    private val transport: Transport,
    private val clock: () -> Long,
    private val elapsedClock: () -> Long,
    private val sessionSource: () -> ProfileSession?,
    private val completionExecutor: Executor,
    private val scheduler: Scheduler,
    private val persist: (List<AuthorLocationCache.Entry>) -> Unit,
    private val interval: () -> Long = { ThreadLocalRandom.current().nextLong(200L, 501L) },
    private val persistDelayMillis: Long = 2_000L,
) {
    fun interface Cancellation {
        fun cancel()
    }

    fun interface Transport {
        fun fetch(session: ProfileSession, author: Int, callback: (ProfileLocationResult) -> Unit): Cancellation
    }

    /** Delayed actions run on the same owner executor as repository methods. */
    fun interface Scheduler {
        fun schedule(action: Runnable, delayMillis: Long): Cancellation
    }

    /** One thread/Activity owns all of its pages, including offscreen prefetch. */
    inner class Owner : AutoCloseable {
        internal var foreground: Boolean = false
            private set
        internal var closed: Boolean = false
            private set

        fun setForeground(foreground: Boolean) {
            if (closed || this.foreground == foreground) return
            this.foreground = foreground
            pruneQueue()
            if (foreground) {
                var onlineDemand = false
                for (subscription in subscriptions.toList()) {
                    if (subscription.owner === this && subscription.online && subscription.isActive()) {
                        for (author in subscription.authors) {
                            onlineDemand = onlineDemand || subscription.needs(author, foregroundOnly = true)
                        }
                        enqueueMissing(subscription)
                    }
                }
                if (onlineDemand) dispatch()
            } else {
                flushPersist()
            }
        }

        override fun close() {
            closed = true
            foreground = false
            for (subscription in subscriptions.toList()) {
                if (subscription.owner === this) subscription.close()
            }
            flushPersist()
        }
    }

    internal class Epoch {
        var valid: Boolean = true
    }

    class Snapshot internal constructor(
        private val epoch: Epoch,
        private val entries: Map<Int, AuthorLocationCache.Entry>,
    ) {
        fun location(author: Int, now: Long): String? {
            val entry = entries[author]
            return if (epoch.valid && entry != null && entry.isFresh(now)) entry.location else null
        }

        fun resolvedLocations(now: Long): Map<Int, String> {
            if (!epoch.valid || entries.isEmpty()) return emptyMap()
            val resolved = LinkedHashMap<Int, String>(entries.size)
            for ((author, entry) in entries) {
                if (entry.isFresh(now)) {
                    entry.location?.let { resolved[author] = it }
                }
            }
            return resolved
        }

        companion object {
            fun empty(): Snapshot = Snapshot(Epoch(), emptyMap())
        }
    }

    inner class Subscription internal constructor(
        authors: Collection<Int>,
        internal val online: Boolean,
        internal val owner: Owner?,
        private var listener: ((Snapshot) -> Unit)?,
    ) : AutoCloseable {
        internal val authors: Set<Int> = LinkedHashSet<Int>().apply {
            for (author in authors) if (author > 0) add(author)
        }
        internal val finished: MutableSet<Int> = LinkedHashSet()
        private val epoch: Epoch = currentEpoch

        internal fun isActive(): Boolean = listener != null && epoch === currentEpoch && epoch.valid

        internal fun needs(author: Int, foregroundOnly: Boolean): Boolean =
            isActive() && online && author in authors && author !in finished &&
                (owner == null || (!owner.closed && (!foregroundOnly || owner.foreground)))

        internal fun publish() {
            val sink = listener
            if (!isActive() || sink == null) return
            val found = LinkedHashMap<Int, AuthorLocationCache.Entry>()
            val activeSession = session
            if (activeSession != null) {
                val now = clock()
                for (author in authors) {
                    val entry = cache.get(AuthorLocationCache.Key(activeSession, author), now)
                    if (entry != null && entry.kind == AuthorLocationCache.Kind.OBSERVATION) {
                        found[author] = entry
                    }
                }
            }
            sink(Snapshot(epoch, found))
        }

        internal fun invalidateAndClear() {
            val sink = listener
            listener = null
            sink?.invoke(Snapshot.empty())
        }

        override fun close() {
            listener = null
            subscriptions.remove(this)
            pruneQueue()
            flushPersist()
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
            if (wakeup !== this) return
            wakeup = null
            dispatch()
        }
    }

    private inner class PersistFlush : Runnable {
        var cancellation: Cancellation? = null
        override fun run() {
            if (persistFlush !== this) return
            persistFlush = null
            flushPersist()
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
    private var persistFlush: PersistFlush? = null
    private var dirty: Boolean = false
    private var nextRequestAt: Long = 0L
    private var loaded: Boolean = false

    fun createOwner(): Owner = Owner()

    fun restore(entries: List<AuthorLocationCache.Entry>) {
        if (loaded) return
        cache.restore(entries, clock())
        loaded = true
        synchronizeSession()
        for (subscription in subscriptions.toList()) {
            subscription.publish()
            enqueueMissing(subscription)
        }
        dispatch()
    }

    /** Cache-only readers register the same way but can never create a profile request. */
    fun subscribe(
        authors: Collection<Int>,
        online: Boolean,
        owner: Owner? = null,
        listener: (Snapshot) -> Unit,
        onRegistered: (Subscription) -> Unit = {},
    ): Subscription {
        synchronizeSession()
        val subscription = Subscription(authors, online, owner, listener)
        subscriptions.add(subscription)
        onRegistered(subscription)
        subscription.publish()
        if (loaded && online && subscription.isActive()) {
            enqueueMissing(subscription)
            if (owner == null || (owner.foreground && !owner.closed)) dispatch()
        }
        return subscription
    }

    /** Called synchronously on an account signal, before its values are safe to capture. */
    fun invalidateSession() {
        flushPersist()
        currentEpoch.valid = false
        queue.clear()
        rounds.clear()
        cancelWakeup()
        for (subscription in subscriptions.toList()) {
            subscription.invalidateAndClear()
        }
        subscriptions.clear()
        session = null
        currentEpoch = Epoch()
        // Keep the physical slot until cancellation has delivered its terminal callback.
        inFlight?.cancellation?.cancel()
    }

    fun synchronizeSession() {
        val latest = sessionSource()
        if (session != latest) {
            invalidateSession()
            session = latest
        }
    }

    private fun enqueueMissing(subscription: Subscription) {
        val activeSession = session ?: return
        if (!subscription.isActive() || !subscription.online || activeSession in rejectedSessions) return
        val now = clock()
        for (author in subscription.authors) {
            val key = AuthorLocationCache.Key(activeSession, author)
            val cached = cache.get(key, now)
            // A cache-satisfied demand is complete. Resuming after expiry is not a new delivery.
            if (cached != null) subscription.finished.add(author)
            val currentInFlight = inFlight
            if (!subscription.needs(author, foregroundOnly = true) || cached != null || key in queue ||
                (currentInFlight != null && !currentInFlight.cancelled &&
                    currentInFlight.epoch === currentEpoch && currentInFlight.key == key)
            ) {
                continue
            }
            val job = rounds.getOrPut(key) { Job(key, activeSession, currentEpoch) }
            queue[key] = job
        }
    }

    private fun needed(author: Int, foregroundOnly: Boolean): Boolean =
        subscriptions.any { it.needs(author, foregroundOnly) }

    private fun pruneQueue() {
        queue.entries.removeIf { !needed(it.key.author, foregroundOnly = true) }
        rounds.entries.removeIf { !needed(it.key.author, foregroundOnly = false) }
        val active = inFlight
        if (active != null && active.epoch === currentEpoch &&
            !needed(active.key.author, foregroundOnly = true) && !active.cancelled
        ) {
            active.cancelled = true
            active.cancellation?.cancel()
        }
        if (queue.isEmpty()) cancelWakeup()
    }

    private fun cancelWakeup() {
        val pending = wakeup ?: return
        wakeup = null
        pending.cancellation?.cancel()
    }

    private fun markDirty() {
        dirty = true
        if (persistFlush == null) {
            val pending = PersistFlush()
            persistFlush = pending
            pending.cancellation = scheduler.schedule(pending, persistDelayMillis)
        }
    }

    private fun cancelPersistFlush() {
        val pending = persistFlush ?: return
        persistFlush = null
        pending.cancellation?.cancel()
    }

    private fun flushPersist() {
        cancelPersistFlush()
        if (!dirty) return
        dirty = false
        persist(cache.snapshot())
    }

    private fun dispatch() {
        synchronizeSession()
        val activeSession = session
        if (!loaded || inFlight != null || activeSession == null ||
            activeSession in rejectedSessions || cache.isPaused(activeSession, clock())
        ) {
            cancelWakeup()
            return
        }
        pruneQueue()
        while (queue.isNotEmpty()) {
            val key = queue.keys.first()
            val job = queue[key]!!
            if (job.epoch !== currentEpoch || cache.get(key, clock()) != null) {
                queue.remove(key)
                continue
            }
            val delay = nextRequestAt - elapsedClock()
            if (delay > 0L) {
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
                if (inFlight === job && (job.cancelled || job.epoch !== currentEpoch)) {
                    job.cancellation?.cancel()
                }
            } catch (_: RuntimeException) {
                completionExecutor.execute { complete(job, ProfileLocationResult.failure()) }
            }
            return
        }
        cancelWakeup()
        flushPersist()
    }

    private fun complete(job: Job, result: ProfileLocationResult) {
        if (inFlight !== job) return
        inFlight = null
        // Keep the full pacing interval after every physical call, including failure/cancellation.
        val gap = interval().coerceIn(200L, 500L)
        nextRequestAt = AuthorLocationCache.addTime(elapsedClock(), gap)
        val now = clock()
        if (result.kind == ProfileLocationResult.Kind.RATE_LIMIT) {
            cache.pause(job.session, now, result.retryAt)
            dirty = true
            flushPersist()
        } else if (result.kind == ProfileLocationResult.Kind.SESSION_REJECTED) {
            rejectedSessions.add(job.session)
        }
        synchronizeSession()
        if (session != null && session in rejectedSessions) {
            queue.clear()
        }
        if (job.epoch !== currentEpoch || !job.epoch.valid) {
            dispatch()
            return
        }
        if (job.cancelled) {
            for (subscription in subscriptions.toList()) enqueueMissing(subscription)
            dispatch()
            return
        }
        when (result.kind) {
            ProfileLocationResult.Kind.SUCCESS -> cache.observe(job.key, result.location, now)
            ProfileLocationResult.Kind.FAILURE -> cache.fail(job.key, now)
            ProfileLocationResult.Kind.NETWORK_FAILURE -> {
                job.networkFailures++
                if (job.networkFailures < 2) {
                    if (needed(job.key.author, foregroundOnly = true)) queue[job.key] = job
                } else {
                    cache.failNetwork(job.key, now)
                }
            }
            ProfileLocationResult.Kind.RATE_LIMIT, ProfileLocationResult.Kind.SESSION_REJECTED -> Unit
        }
        if (result.kind != ProfileLocationResult.Kind.NETWORK_FAILURE || job.networkFailures >= 2) {
            rounds.remove(job.key)
            for (subscription in subscriptions) {
                if (subscription.online && job.key.author in subscription.authors) {
                    subscription.finished.add(job.key.author)
                }
            }
        }
        if (result.kind == ProfileLocationResult.Kind.SUCCESS ||
            result.kind == ProfileLocationResult.Kind.FAILURE ||
            (result.kind == ProfileLocationResult.Kind.NETWORK_FAILURE && job.networkFailures >= 2)
        ) {
            markDirty()
        }
        for (subscription in subscriptions.toList()) {
            if (job.key.author in subscription.authors) subscription.publish()
        }
        dispatch()
    }
}
