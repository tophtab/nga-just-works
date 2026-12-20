package sp.phone.task

import android.os.Handler
import android.os.Looper
import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONObject
import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import gov.anzong.androidnga.common.util.ForumUtils
import gov.anzong.androidnga.http.OnHttpCallBack
import okhttp3.Request
import sp.phone.common.UserManagerImpl
import sp.phone.mvp.model.entity.SubBoard
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/** BOARD.SUBSCRIPTION.SET. One-shot transport; subscription operations own completion lifetime. */
open class SubscribeSubBoardTask {

    private var mService = SubBoardSubscriptionClient()

    /** Applies the captured target, independent of a switch's transient UI state. */
    fun setSubscribed(subBoard: SubBoard, subscribed: Boolean, callBack: OnHttpCallBack<String>) {
        if (subscribed) {
            subscribe(subBoard, callBack)
        } else {
            unsubscribe(subBoard, callBack)
        }
    }

    fun subscribe(subBoard: SubBoard, callBack: OnHttpCallBack<String>) {
        try {
            observe(mService.post(getUrl(subBoard, true)), callBack, "取消屏蔽成功，请刷新界面！")
        } catch (invalid: RuntimeException) {
            callBack.onError(SubBoardSubscriptionClient.failure(invalid, false).message)
        }
    }

    fun unsubscribe(subBoard: SubBoard, callBack: OnHttpCallBack<String>) {
        try {
            observe(mService.post(getUrl(subBoard, false)), callBack, "屏蔽子板块成功，请刷新界面！")
        } catch (invalid: RuntimeException) {
            callBack.onError(SubBoardSubscriptionClient.failure(invalid, false).message)
        }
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
        @Volatile
        private var sIoExecutor: Executor? = null

        @Volatile
        private var sMainExecutor: Executor? = null

        private val CNTRL_REGEX = Regex("[\\p{Cntrl}]")

        private object DefaultExecutors {
            val IO: Executor = Executors.newCachedThreadPool { runnable ->
                Thread(runnable, "sub-board-subscription").apply { isDaemon = true }
            }
            val MAIN: Executor = object : Executor {
                @Volatile
                private var handler: Handler? = null

                override fun execute(command: Runnable) {
                    var mainHandler = handler
                    if (mainHandler == null) {
                        mainHandler = Handler(Looper.getMainLooper())
                        handler = mainHandler
                    }
                    mainHandler.post(command)
                }
            }
        }

        @JvmStatic
        fun setExecutorsForTest(ioExecutor: Executor?, mainExecutor: Executor?) {
            sIoExecutor = ioExecutor
            sMainExecutor = mainExecutor
        }

        private fun ioExecutor(): Executor = sIoExecutor ?: DefaultExecutors.IO

        private fun mainExecutor(): Executor = sMainExecutor ?: DefaultExecutors.MAIN

        private fun observe(
            submission: SubBoardSubscriptionClient.Submission,
            callBack: OnHttpCallBack<String>,
            successMessage: String,
        ) {
            val main = mainExecutor()
            ioExecutor().execute {
                submission.enqueue(object : SubBoardSubscriptionClient.Listener {
                    override fun onError(failure: SubBoardSubscriptionClient.Failure) {
                        val message = SubBoardSubscriptionClient.failure(failure, true).message
                        main.execute { callBack.onError(message) }
                    }

                    override fun onSuccess(text: String) {
                        main.execute {
                            val envelope = parseEnvelope(text)
                            if (isSuccessfulResponse(envelope)) {
                                callBack.onSuccess(successMessage)
                            } else if (envelope != null && envelope.containsKey("error")) {
                                callBack.onError(rejectionMessage(envelope["error"]))
                            } else {
                                val data = data(envelope)
                                if (data != null && data.containsKey("error")) {
                                    callBack.onError(rejectionMessage(data["error"]))
                                } else {
                                    // HTTP 200, HTML, malformed/unknown data and incidental text do not
                                    // confirm this write. Retain the last saved value and release pending.
                                    callBack.onError(SubBoardSubscriptionClient.UNKNOWN_MESSAGE)
                                }
                            }
                        }
                    }
                })
            }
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
