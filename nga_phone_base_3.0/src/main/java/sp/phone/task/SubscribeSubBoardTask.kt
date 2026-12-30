package sp.phone.task

import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONObject
import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import gov.anzong.androidnga.common.util.ForumUtils
import gov.anzong.androidnga.common.util.suspendRunCatching
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Request
import sp.phone.common.UserManagerImpl
import sp.phone.mvp.model.entity.SubBoard
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** BOARD.SUBSCRIPTION.SET. One-shot transport; subscription operations own completion lifetime. */
open class SubscribeSubBoardTask(
    private val service: SubBoardSubscriptionClient = SubBoardSubscriptionClient(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    /** Applies the captured target, independent of a switch's transient UI state. */
    suspend fun setSubscribed(subBoard: SubBoard, subscribed: Boolean): Result<String> =
        if (subscribed) subscribe(subBoard) else unsubscribe(subBoard)

    suspend fun subscribe(subBoard: SubBoard): Result<String> =
        submit(subBoard, true, "取消屏蔽成功，请刷新界面！")

    suspend fun unsubscribe(subBoard: SubBoard): Result<String> =
        submit(subBoard, false, "屏蔽子板块成功，请刷新界面！")

    private suspend fun submit(
        subBoard: SubBoard,
        isSubscribe: Boolean,
        successMessage: String,
    ): Result<String> = suspendRunCatching {
        val request = try {
            getUrl(subBoard, isSubscribe)
        } catch (invalid: RuntimeException) {
            throw SubBoardSubscriptionClient.failure(invalid, false)
        }
        val text = withContext(ioDispatcher) {
            awaitSubmission(service.post(request))
        }
        parseResponse(text, successMessage)
    }

    /** Legacy name retained for the UI boundary; now returns the fully captured HTTPS Request. */
    private fun getUrl(subBoard: SubBoard, isSubscribe: Boolean): Request {
        val type = subBoard.type
        val action = SubBoardSubscriptionAction.forTarget(type, isSubscribe)
        val parentFid = subBoard.parentFidStr
        val fid = if (type == 1) subBoard.tidStr else subBoard.fid.toString()
        val manager = UserManagerImpl.getInstance()
        val user = manager.activeUser
        val selected = user != null || manager.userSize > 0
        val snapshot = SubBoardSubscriptionClient.Snapshot(
            ForumUtils.getAvailableDomain(),
            selected,
            user?.userId,
            user?.cid,
            RetrofitHelper.getInstance().userAgent,
        )
        return snapshot.request(type, parentFid, fid, action)
    }

    companion object {
        private val CNTRL_REGEX = Regex("[\\p{Cntrl}]")

        private suspend fun awaitSubmission(submission: SubBoardSubscriptionClient.Submission): String =
            suspendCancellableCoroutine { cont ->
                val handle = submission.enqueue(object : SubBoardSubscriptionClient.Listener {
                    override fun onError(failure: SubBoardSubscriptionClient.Failure) {
                        if (cont.isActive) {
                            cont.resumeWithException(SubBoardSubscriptionClient.failure(failure, true))
                        }
                    }

                    override fun onSuccess(text: String) {
                        if (cont.isActive) {
                            cont.resume(text)
                        }
                    }
                })
                cont.invokeOnCancellation { handle.cancel() }
            }

        private fun parseResponse(text: String, successMessage: String): String {
            val envelope = parseEnvelope(text)
            if (isSuccessfulResponse(envelope)) {
                return successMessage
            }
            if (envelope != null && envelope.containsKey("error")) {
                throw IllegalStateException(rejectionMessage(envelope["error"]))
            }
            val data = data(envelope)
            if (data != null && data.containsKey("error")) {
                throw IllegalStateException(rejectionMessage(data["error"]))
            }
            // HTTP 200, HTML, malformed/unknown data and incidental text do not
            // confirm this write. Retain the last saved value and release pending.
            throw IllegalStateException(SubBoardSubscriptionClient.UNKNOWN_MESSAGE)
        }

        private fun parseEnvelope(response: String?): JSONObject? {
            return try {
                var text = response!!.trim()
                val marker = "/*\$js\$*/"
                if (text.startsWith(marker)) text = text.substring(marker.length)
                if (text.endsWith(marker)) text = text.substring(0, text.length - marker.length)
                JSON.parseObject(text)
            } catch (_: RuntimeException) {
                null
            }
        }

        private fun data(envelope: JSONObject?): JSONObject? {
            if (envelope == null) return null
            val data = envelope["data"]
            return data as? JSONObject
        }

        private fun isSuccessfulResponse(envelope: JSONObject?): Boolean {
            // Preserve the existing structured success contract, never broaden an unknown body.
            if (envelope == null || envelope.containsKey("error")) return false
            val data = data(envelope)
            if (data == null || data.containsKey("error")) return false
            val message = data["0"]
            return message is String && message.contains("成功")
        }

        private fun rejectionMessage(error: Any?): String {
            val message = if (error is JSONObject) error["0"] else error
            if (message !is String || message.isEmpty()) return "服务器拒绝了订阅设置。"
            val text = message.replace(CNTRL_REGEX, " ")
            return "服务器拒绝订阅设置：" + text.substring(0, minOf(text.length, 512))
        }
    }
}
