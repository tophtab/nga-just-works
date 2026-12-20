package sp.phone.profile

import sp.phone.http.bean.ThreadData
import java.lang.ref.WeakReference
import java.util.concurrent.Executor
import java.util.function.Consumer
import java.util.function.LongSupplier

/** View-owned metadata delivery, independent of Android scheduling and lifecycle classes. */
class AuthorLocationPage @JvmOverloads constructor(
    private val repository: AuthorLocationRepository,
    private val whenSessionSettled: Executor,
    private val sessionSignal: LongSupplier,
    private val display: Consumer<Delivery>,
    private val threadOwner: AuthorLocationRepository.Owner? = null,
) : AutoCloseable {

    class Delivery(
        @JvmField val generation: Long,
        @JvmField val snapshot: AuthorLocationRepository.Snapshot,
    )

    private var subscription: AuthorLocationRepository.Subscription? = null
    private var lastDeliveredData: ThreadData? = null
    private var latest: Delivery? = null
    private var pendingSequence: Long = 0
    private var generation: Long = 0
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
        val signal = sessionSignal.asLong
        val authors = ArticleAuthorIds.fromPage(data)
        // Keep the active consumer and generation alive: it must still publish invalidation
        // while the replacement waits for settled account values.
        val owner = WeakReference(this)
        whenSessionSettled.execute {
            owner.get()?.replace(sequence, signal, authors, online)
        }
    }

    private fun replace(sequence: Long, signal: Long, authors: Set<Int>, online: Boolean) {
        if (closed || pendingSequence != sequence) return
        if (sessionSignal.asLong != signal) {
            clear()
            return
        }
        val version = ++generation
        val previous = subscription
        subscription = null
        val replacement = repository.subscribe(
            authors,
            online,
            threadOwner,
            DeliverySink(this, version, previous),
        ) { registered ->
            if (!closed && generation == version) {
                subscription = registered
            } else {
                registered.close()
            }
        }
        // subscribe publishes synchronously. Its callback may close/reset this page or even
        // install another subscription; never retain that obsolete returned handle.
        if (closed || generation != version) {
            replacement.close()
        }
    }

    fun replay() {
        val current = latest
        if (isCurrent(current)) display.accept(current!!)
    }

    fun isCurrent(delivery: Delivery?): Boolean =
        !closed && delivery != null && delivery.generation == generation

    private fun accept(version: Long, snapshot: AuthorLocationRepository.Snapshot) {
        if (!closed && generation == version) {
            val delivery = Delivery(version, snapshot)
            latest = delivery
            display.accept(delivery)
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

    /** The app repository must not retain a page or its lifecycle/adapter output callback. */
    private class DeliverySink(
        owner: AuthorLocationPage,
        private val generation: Long,
        private var previous: AuthorLocationRepository.Subscription?,
    ) : Consumer<AuthorLocationRepository.Snapshot> {
        private val owner = WeakReference(owner)

        override fun accept(snapshot: AuthorLocationRepository.Snapshot) {
            // The first publication is synchronous, after the new consumer is registered and
            // before subscribe dispatches. Retire the old consumer here so removed queued
            // authors cannot start during the handoff, and invalidation has no observer gap.
            previous?.close()
            previous = null
            owner.get()?.accept(generation, snapshot)
        }
    }
}
