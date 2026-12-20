package sp.phone.mvp.model.entity

import java.util.Objects

/** Immutable snapshot of exactly the identity compared by ThreadPageInfo.equals. */
class ThreadPageKey private constructor(info: ThreadPageInfo) {
    private val tid: Int = info.tid
    private val pid: Int = info.pid
    private val cached: Boolean
    private val cacheTid: Int
    private val owner: String?
    private val layoutId: String?

    init {
        val entry = info.cacheEntry
        cached = entry != null
        cacheTid = entry?.tid ?: 0
        owner = entry?.owner
        layoutId = entry?.layoutId
    }

    override fun equals(other: Any?): Boolean {
        if (other !is ThreadPageKey) return false
        return tid == other.tid &&
            pid == other.pid &&
            cached == other.cached &&
            cacheTid == other.cacheTid &&
            Objects.equals(owner, other.owner) &&
            Objects.equals(layoutId, other.layoutId)
    }

    override fun hashCode(): Int = Objects.hash(tid, pid, cached, cacheTid, owner, layoutId)

    companion object {
        @JvmStatic
        fun from(info: ThreadPageInfo): ThreadPageKey = ThreadPageKey(Objects.requireNonNull(info))
    }
}
