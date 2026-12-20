package sp.phone.ai.summary

import java.util.ArrayDeque
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.function.Consumer
import java.util.function.LongSupplier

/** One profile collection call at a time, with a quiet interval after its response closes. */
class ProfileRequestQueue(
    private val elapsedClock: LongSupplier,
    private val scheduler: Scheduler,
) {

    fun interface Scheduler {
        fun schedule(action: Runnable, delayMillis: Long): SummaryController.Cancelable
    }

    private object Shared {
        val INSTANCE: ProfileRequestQueue = create()

        private fun create(): ProfileRequestQueue {
            val timer = ScheduledThreadPoolExecutor(1) { action ->
                Thread(action, "nga-profile-requests").apply {
                    isDaemon = true
                }
            }
            timer.removeOnCancelPolicy = true
            return ProfileRequestQueue(
                LongSupplier { TimeUnit.NANOSECONDS.toMillis(System.nanoTime()) },
                Scheduler { action, delay ->
                    val future = timer.schedule(action, delay, TimeUnit.MILLISECONDS)
                    SummaryController.Cancelable { future.cancel(false) }
                },
            )
        }
    }

    inner class Ticket internal constructor(
        internal val start: Consumer<Ticket>,
    ) : SummaryController.Cancelable {

        /** Call only after the transport callback has finished reading/closing its response. */
        fun complete() {
            release(this, true)
        }

        /** No transport was enqueued; preserve the preceding call's cooldown. */
        fun skip() {
            release(this, false)
        }

        override fun cancel() {
            val pending: Wakeup?
            synchronized(this@ProfileRequestQueue) {
                queue.remove(this)
                pending = if (queue.isEmpty()) wakeup else null
                if (pending != null) {
                    wakeup = null
                }
            }
            pending?.cancel()
            // An active ticket stays owned until its callback closes/completes the call.
        }
    }

    private inner class Wakeup : Runnable {
        var cancellation: SummaryController.Cancelable = SummaryController.Cancelable.NONE

        override fun run() {
            synchronized(this@ProfileRequestQueue) {
                if (wakeup !== this) {
                    return
                }
                wakeup = null
            }
            dispatch()
        }

        fun cancel() {
            val handle: SummaryController.Cancelable
            synchronized(this@ProfileRequestQueue) {
                handle = cancellation
            }
            handle.cancel()
        }
    }

    private val queue = ArrayDeque<Ticket>()
    private var active: Ticket? = null
    private var wakeup: Wakeup? = null
    private var completedAt = 0L
    private var hasCompleted = false

    fun enqueue(start: Consumer<Ticket>): Ticket {
        val ticket = Ticket(start)
        synchronized(this) {
            queue.addLast(ticket)
        }
        dispatch()
        return ticket
    }

    private fun release(ticket: Ticket, completedCall: Boolean) {
        synchronized(this) {
            if (active !== ticket) {
                return
            }
            active = null
            if (completedCall) {
                completedAt = elapsedClock.asLong
                hasCompleted = true
            }
        }
        dispatch()
    }

    private fun dispatch() {
        val ready: Ticket?
        val pending: Wakeup?
        val delay: Long
        synchronized(this) {
            if (active != null || wakeup != null || queue.isEmpty()) {
                return
            }
            delay = if (hasCompleted) {
                REQUEST_INTERVAL_MILLIS - (elapsedClock.asLong - completedAt)
            } else {
                0L
            }
            if (delay > 0L) {
                pending = Wakeup()
                wakeup = pending
                ready = null
            } else {
                ready = queue.removeFirst()
                active = ready
                pending = null
            }
        }
        // Neither transport dispatch nor a possibly synchronous scheduler holds the queue lock.
        if (ready != null) {
            ready.start.accept(ready)
        } else if (pending != null) {
            val handle = scheduler.schedule(pending, delay)
            val stale: Boolean
            synchronized(this) {
                stale = wakeup !== pending
                if (!stale) {
                    pending.cancellation = handle
                }
            }
            if (stale) {
                handle.cancel()
            }
        }
    }

    companion object {
        const val REQUEST_INTERVAL_MILLIS = 500L

        @JvmStatic
        fun shared(): ProfileRequestQueue = Shared.INSTANCE
    }
}
