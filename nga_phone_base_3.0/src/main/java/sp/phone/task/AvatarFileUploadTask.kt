package sp.phone.task

import android.net.Uri
import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONReader
import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import gov.anzong.androidnga.activity.AvatarImageInput
import gov.anzong.androidnga.common.base.JavaBean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.util.Arrays
import java.util.concurrent.atomic.AtomicBoolean
import java.util.function.BooleanSupplier

/** Upload precisely the confirmed preview. No legacy URL entry or external image host. */
class AvatarFileUploadTask @JvmOverloads constructor(
    private val notifier: onFileUploaded,
    private val uri: Uri?,
    prepared: AvatarImageInput.Prepared,
    private val allowed: BooleanSupplier,
    forum: String?,
    cookie: String?,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) {
    private val transport = AvatarAttachmentUpload(
        forum,
        cookie,
        RetrofitHelper.getInstance().userAgent,
        this::mayContinue,
        AvatarAttachmentUpload.Connections { url -> url.openConnection() as HttpURLConnection },
    )
    private val snapshot: ByteArray = prepared.copyUploadBytes()
    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)
    private val cancelled = AtomicBoolean(false)
    private val started = AtomicBoolean(false)
    @Volatile
    private var activeJob: Job? = null

    private fun mayContinue(): Boolean = !cancelled.get() && allowed.asBoolean

    fun execute() {
        if (!started.compareAndSet(false, true)) return
        if (cancelled.get()) {
            Arrays.fill(snapshot, 0.toByte())
            return
        }
        val launched = scope.launch {
            val result = try {
                withContext(ioDispatcher) {
                    try {
                        if (mayContinue()) transport.send(snapshot) else null
                    } finally {
                        Arrays.fill(snapshot, 0.toByte())
                    }
                }
            } catch (e: CancellationException) {
                Arrays.fill(snapshot, 0.toByte())
                throw e
            } catch (_: Exception) {
                Arrays.fill(snapshot, 0.toByte())
                null
            }
            if (cancelled.get()) return@launch
            if (result != null && mayContinue()) {
                notifier.finishUpload(result, uri)
            } else {
                notifier.failedUpload()
            }
        }
        activeJob = launched
        if (cancelled.get()) {
            launched.cancel()
        }
        launched.invokeOnCompletion {
            Arrays.fill(snapshot, 0.toByte())
            if (activeJob === launched) {
                activeJob = null
            }
        }
    }

    fun cancelUpload() {
        cancelled.set(true)
        transport.cancel()
        val current = activeJob
        activeJob = null
        if (current != null) {
            current.cancel()
        } else {
            Arrays.fill(snapshot, 0.toByte())
        }
    }

    interface onFileUploaded {
        fun finishUpload(picUrl: String, uri: Uri?): Int
        fun failedUpload() {}
    }

    class NonameUploadResponse : JavaBean {
        @JvmField
        var error: Boolean = false

        @JvmField
        var errorinfo: String? = null

        @JvmField
        var data: String? = null
    }

    companion object {
        /** Keep this external endpoint's envelope independent of NGA attachment responses. */
        @JvmStatic
        fun decodeUploadResponse(payload: String?): NonameUploadResponse? =
            JSON.parseObject(
                payload,
                NonameUploadResponse::class.java,
                JSONReader.Feature.AllowUnQuotedFieldNames,
            )
    }
}
