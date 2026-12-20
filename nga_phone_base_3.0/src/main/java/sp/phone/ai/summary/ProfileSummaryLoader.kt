package sp.phone.ai.summary

import sp.phone.ai.AiProfilePrompt
import java.util.Collections

/** Sequential first-page topic/reply samples for one frozen profile UID. */
class ProfileSummaryLoader(
    private val pages: PageSource,
) {

    enum class Kind { TOPICS, REPLIES }

    class Page(
        @JvmField val uid: String?,
        @JvmField val kind: Kind?,
        entries: List<ProfileSummaryInput.Entry>,
    ) {
        @JvmField
        val entries: List<ProfileSummaryInput.Entry> = Collections.unmodifiableList(
            ArrayList(entries.subList(0, minOf(entries.size, ProfileSummaryInput.MAX_ITEMS_PER_PAGE))),
        )
    }

    interface PageCallback {
        fun onSuccess(page: Page?)

        fun onError(safeMessage: String?)
    }

    fun interface PageSource {
        /** There is intentionally no page argument or pagination result. */
        fun loadFirstPage(
            uid: String?,
            kind: Kind?,
            callback: PageCallback,
        ): SummaryController.Cancelable
    }

    fun load(
        uid: String?,
        userName: String?,
        callback: SummaryController.Callback,
    ): SummaryController.Cancelable {
        return load(uid, userName, AiProfilePrompt.DEFAULT, callback)
    }

    fun load(
        uid: String?,
        userName: String?,
        profilePrompt: AiProfilePrompt,
        callback: SummaryController.Callback,
    ): SummaryController.Cancelable {
        if (uid == null || !UID_PATTERN.matches(uid)) {
            callback.onError("用户资料尚未就绪")
            return SummaryController.Cancelable.NONE
        }
        val load = Load(uid, userName, profilePrompt, callback)
        load.request(Kind.TOPICS, 0)
        return load
    }

    private inner class Load(
        val uid: String,
        val userName: String?,
        val profilePrompt: AiProfilePrompt,
        val callback: SummaryController.Callback,
    ) : SummaryController.Cancelable {
        var topics: List<ProfileSummaryInput.Entry>? = null
        var current: Attempt? = null
        var stopped = false

        fun request(kind: Kind, emptyRetries: Int) {
            val attempt = Attempt(kind, emptyRetries)
            synchronized(this) {
                if (stopped) {
                    return
                }
                current = attempt
            }
            try {
                // A source may synchronously read/complete; never hold the lifecycle lock here.
                val call = pages.loadFirstPage(
                    uid,
                    kind,
                    object : PageCallback {
                        override fun onSuccess(page: Page?) {
                            accept(attempt, page)
                        }

                        override fun onError(message: String?) {
                            fail(attempt, message)
                        }
                    },
                )
                // A fake or cached source may complete synchronously before returning its handle.
                val stale: Boolean
                synchronized(this) {
                    stale = stopped || current !== attempt
                    if (!stale) {
                        attempt.call = call
                    }
                }
                if (stale) {
                    call.cancel()
                }
            } catch (_: RuntimeException) {
                // This also owns a synchronous failure when the second read is started from an
                // asynchronous first-page callback, outside SummaryController.start's stack.
                fail(attempt, "无法读取 NGA 内容，请稍后重试")
            }
        }

        fun accept(attempt: Attempt, page: Page?) {
            val invalid: Boolean
            val retry: Boolean
            val selectedTopics: List<ProfileSummaryInput.Entry>?
            synchronized(this) {
                if (stopped || current !== attempt) {
                    return
                }
                // Retire the exact attempt before accepting another callback of the same kind.
                current = null
                invalid = page == null || uid != page.uid || attempt.kind != page.kind
                retry = !invalid && page!!.entries.isEmpty() && attempt.emptyRetries < MAX_EMPTY_RETRIES
                selectedTopics = topics
                if (invalid || (!retry && attempt.kind == Kind.REPLIES)) {
                    stopped = true
                    topics = null
                } else if (!retry) {
                    topics = page!!.entries
                }
            }
            if (invalid) {
                attempt.call.cancel()
                callback.onError("用户资料已变化，请重新发起总结")
            } else if (retry) {
                request(attempt.kind, attempt.emptyRetries + 1)
            } else if (attempt.kind == Kind.TOPICS) {
                request(Kind.REPLIES, 0)
            } else {
                val input = ProfileSummaryInput(uid, userName, selectedTopics, page!!.entries)
                if (input.isEmpty()) {
                    callback.onError("没有可用于总结的近期公开内容")
                } else {
                    callback.onSuccess(input.toPrompt(profilePrompt))
                }
            }
        }

        fun fail(attempt: Attempt, message: String?) {
            val active: SummaryController.Cancelable
            synchronized(this) {
                if (stopped || current !== attempt) {
                    return
                }
                stopped = true
                active = attempt.call
                current = null
                topics = null
            }
            active.cancel()
            callback.onError(message)
        }

        override fun cancel() {
            val active: SummaryController.Cancelable
            synchronized(this) {
                stopped = true
                active = current?.call ?: SummaryController.Cancelable.NONE
                current = null
                topics = null
            }
            active.cancel()
        }
    }

    private class Attempt(
        val kind: Kind,
        val emptyRetries: Int,
    ) {
        var call: SummaryController.Cancelable = SummaryController.Cancelable.NONE
    }

    companion object {
        private const val MAX_EMPTY_RETRIES = 2
        private val UID_PATTERN = Regex("[1-9][0-9]{0,18}")
    }
}
