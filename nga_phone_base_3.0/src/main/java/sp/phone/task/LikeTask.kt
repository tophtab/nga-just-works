package sp.phone.task

import com.alibaba.fastjson2.JSON
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.ContextUtils
import sp.phone.vote.PostVoteRepository
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean

/** topic_recommend transport. The caller owns the account epoch and once-only state reduction. */
open class LikeTask(
    private val transport: Transport,
    private val failureMessage: String?,
) {
    fun interface VoteCallback {
        fun onResult(message: String?, delta: Int?, state: Int)
    }

    /** Small test seam; the default implementation uses RetrofitServiceKt via TaskCoroutineBridge. */
    fun interface Transport {
        fun post(parameters: Map<String, String>, cookie: String, response: Response)
    }

    interface Response {
        fun onSuccess(payload: String?)
        fun onFailure()
    }

    constructor() : this(
        Transport { parameters, cookie, response ->
            TaskCoroutineBridge.postWithCookie(
                parameters,
                cookie,
                { payload -> response.onSuccess(payload) },
                { response.onFailure() },
            )
        },
        ContextUtils.getString(R.string.network_error),
    )

    fun vote(request: PostVoteRepository.Request, callback: VoteCallback) {
        val parameters = hashMapOf(
            "__lib" to "topic_recommend",
            "__act" to "add",
            "raw" to "3",
            "__output" to "8",
            "value" to request.command.toString(),
            "tid" to request.key.tid.toString(),
            "pid" to request.key.pid.toString(),
        )
        val terminal = AtomicBoolean()
        val response = object : Response {
            override fun onSuccess(payload: String?) {
                if (!terminal.compareAndSet(false, true)) return
                val delta = decodeDelta(payload)
                if (!PostVoteRepository.validDelta(request.command, delta)) {
                    callback.onResult(failureMessage, null, request.beforeChoice)
                    return
                }
                val message = try {
                    decodeConfirmedResult(payload)
                } catch (_: RuntimeException) {
                    callback.onResult(failureMessage, null, request.beforeChoice)
                    return
                }
                callback.onResult(message, delta, stateAfter(request.command, delta!!))
            }

            override fun onFailure() {
                if (terminal.compareAndSet(false, true)) {
                    callback.onResult(failureMessage, null, request.beforeChoice)
                }
            }
        }
        try {
            // Both fields and Cookie belong to this request, not whichever account is active on IO.
            transport.post(Collections.unmodifiableMap(HashMap(parameters)), request.cookieHeader(), response)
        } catch (_: RuntimeException) {
            response.onFailure()
        }
    }

    companion object {
        const val SUPPORT = 1
        const val OPPOSE = -1
        const val STATE_NONE = 0
        const val STATE_UP = 1
        const val STATE_DOWN = -1

        private val DELTA_REGEX = Regex("-?[12]")

        /** Missing/zero/malformed/error deltas are not successful vote observations. */
        @JvmStatic
        fun decodeDelta(payload: String?): Int? {
            return try {
                val root = JSON.parseObject(payload)
                if (root == null || root.containsKey("error") || root.containsKey("__error")) return null
                val data = root.getJSONObject("data")
                val raw = data?.get("1")
                if (raw !is String && raw !is Int && raw !is Long) return null
                val value = raw.toString().trim()
                if (!DELTA_REGEX.matches(value)) return null
                value.toInt()
            } catch (_: RuntimeException) {
                null
            }
        }

        @JvmStatic
        fun expectedState(current: Int, like: Int): Int {
            val target = if (like == SUPPORT) STATE_UP else STATE_DOWN
            return if (current == target) STATE_NONE else target
        }

        @JvmStatic
        fun stateAfter(like: Int, delta: Int): Int {
            if (like == SUPPORT && delta > 0) return STATE_UP
            if (like == OPPOSE && delta < 0) return STATE_DOWN
            return STATE_NONE
        }

        @JvmStatic
        fun decodeResult(payload: String?): String? {
            // Preserve the shared decoder's nullable/string-coercion contract. Mutation success
            // requires the stricter message and delta validation in the transport boundary.
            return JSON.parseObject(payload).getJSONObject("data").getString("0")
        }

        private fun decodeConfirmedResult(payload: String?): String {
            val message = JSON.parseObject(payload).getJSONObject("data")["0"]
            if (message !is String || message.trim().isEmpty()) {
                throw IllegalArgumentException("Missing vote result")
            }
            return message
        }
    }
}
