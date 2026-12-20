package sp.phone.replycontext

import sp.phone.replycontext.ReplyHeaderReference.Target
import java.util.Collections
import java.util.function.BooleanSupplier
import java.util.function.Consumer

/** One response's main-thread recovery owner. No parent traversal, account retry or page fan-out. */
class ReplyContextCoordinator(
    targets: Set<Target?>,
    private val source: Source,
    private val current: BooleanSupplier,
    private val foreground: BooleanSupplier,
    private val changed: Consumer<Target>,
) {
    fun interface Result<T> {
        fun complete(value: T?)
    }

    interface Source {
        fun original(target: Target): Original?
        fun cached(targets: Set<Target>, callback: Result<Map<Target, ReplyContextBody>>)
        fun load(target: Target, callback: Result<ReplyContextBody>)
    }

    class Original(
        @JvmField val present: Boolean,
        @JvmField val body: ReplyContextBody?,
    )

    private val targets: Set<Target>
    private val bodies = HashMap<Target, ReplyContextBody>()
    private val originalChecked = HashSet<Target>()
    private val resolved = HashSet<Target>()
    private val attempted = HashSet<Target>()
    private val waiting = LinkedHashSet<Target>()
    private var cacheStarted = false
    private var cacheFinished = false
    private var closed = false
    private var inFlight: Target? = null

    init {
        val bounded = LinkedHashSet<Target>()
        for (target in targets) {
            if (bounded.size >= MAX_TARGETS) break
            if (target != null) bounded.add(target)
        }
        this.targets = Collections.unmodifiableSet(bounded)
    }

    /** Called only for an actually bound child; original-page hits require no callback/notification. */
    fun getOrRequest(target: Target?): ReplyContextBody? {
        if (!valid() || target == null || !targets.contains(target)) return null
        if (resolved.contains(target)) return bodies[target]
        if (originalChecked.add(target)) {
            val original = source.original(target)
            if (original != null && original.present) {
                remember(target, original.body)
                return bodies[target] // Known empty/blocked/ambiguous source is not bypassed.
            }
        }
        if (!foreground.asBoolean) return null
        waiting.add(target)
        if (!cacheStarted) {
            cacheStarted = true
            try {
                source.cached(targets, Result(::cacheComplete))
            } catch (_: RuntimeException) {
                cacheComplete(emptyMap())
            }
        }
        pump()
        return bodies[target]
    }

    private fun cacheComplete(cached: Map<Target, ReplyContextBody>?) {
        if (!valid() || cacheFinished) return
        cacheFinished = true
        if (cached != null) {
            for (entry in cached.entries) {
                val target: Target? = entry.key
                if (target == null || !targets.contains(target) || resolved.contains(target)) continue
                val body: ReplyContextBody? = entry.value
                if (body != null && target != body.target) continue
                remember(target, body)
                notifyReady(target)
            }
        }
        pump()
    }

    private fun pump() {
        if (!valid() || !foreground.asBoolean || !cacheFinished || inFlight != null ||
            attempted.size >= MAX_NETWORK_PARENTS
        ) return
        val iterator = waiting.iterator()
        var next: Target? = null
        while (iterator.hasNext()) {
            val candidate = iterator.next()
            iterator.remove()
            if (!resolved.contains(candidate) && !attempted.contains(candidate)) {
                next = candidate
                break
            }
        }
        val requested = next ?: return
        attempted.add(requested)
        inFlight = requested
        val callback = Result<ReplyContextBody> { body ->
            if (!valid() || inFlight !== requested) return@Result
            inFlight = null
            remember(requested, body)
            notifyReady(requested)
            pump()
        }
        try {
            source.load(requested, callback)
        } catch (_: RuntimeException) {
            callback.complete(null)
        }
    }

    private fun remember(target: Target, body: ReplyContextBody?) {
        resolved.add(target)
        if (body != null && target == body.target) {
            bodies[target] = body
        }
    }

    private fun valid(): Boolean = !closed && current.asBoolean

    private fun notifyReady(target: Target) {
        if (valid() && foreground.asBoolean && bodies.containsKey(target)) {
            changed.accept(target)
        }
    }

    /** Resume keeps the same attempts/cache; it never resets a page's network budget. */
    fun resume() {
        if (!valid() || !foreground.asBoolean) return
        for (target in bodies.keys) {
            notifyReady(target)
        }
        pump()
    }

    fun close() {
        closed = true
        waiting.clear()
        bodies.clear()
        resolved.clear()
        inFlight = null
    }

    companion object {
        const val MAX_NETWORK_PARENTS: Int = 3
        const val MAX_TARGETS: Int = 128
    }
}
