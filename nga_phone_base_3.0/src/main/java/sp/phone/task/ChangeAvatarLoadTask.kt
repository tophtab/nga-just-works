package sp.phone.task

import android.graphics.Bitmap
import android.widget.ImageView
import gov.anzong.androidnga.common.util.NLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sp.phone.util.HttpUtil
import sp.phone.util.ImageUtils
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.util.concurrent.atomic.AtomicBoolean

open class ChangeAvatarLoadTask @JvmOverloads constructor(
    private val view: ImageView,
    private val floor: Int,
    private val callBack: ChangeAvatarLoadCompleteCallBack,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) {
    interface ChangeAvatarLoadCompleteCallBack {
        fun OnAvatarLoadStart(url: String?)
        fun OnAvatarLoadComplete(url: String?, result: Bitmap?)
    }

    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)
    private val cancelled = AtomicBoolean(false)
    private val started = AtomicBoolean(false)
    private val completed = AtomicBoolean(false)
    @Volatile
    private var activeJob: Job? = null
    @Volatile
    private var uri: String? = null

    fun execute(vararg params: String) {
        if (params.size < 2 || cancelled.get() || !started.compareAndSet(false, true)) return
        val avatarUrl = params[0]
        val avatarLocalPath = params[1]
        uri = avatarUrl
        val launched = scope.launch {
            callBack.OnAvatarLoadStart(avatarUrl)
            val bitmap = try {
                withContext(ioDispatcher) {
                    loadAvatar(avatarUrl, avatarLocalPath)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (cancelled.get() || !completed.compareAndSet(false, true)) return@launch
            if (bitmap != null) {
                view.setImageBitmap(bitmap)
            }
            callBack.OnAvatarLoadComplete(uri, bitmap)
        }
        activeJob = launched
        if (cancelled.get()) {
            launched.cancel()
        }
        launched.invokeOnCompletion {
            if (activeJob === launched) {
                activeJob = null
            }
        }
    }

    private fun loadAvatar(avatarUrl: String, avatarLocalPath: String): Bitmap? {
        HttpUtil.downImage(avatarUrl, avatarLocalPath)
        val downloaded = try {
            FileInputStream(avatarLocalPath).use { true }
        } catch (_: FileNotFoundException) {
            NLog.d(TAG, "avatar $avatarUrl is failed to download")
            false
        }
        return if (downloaded) ImageUtils.loadAvatarFromSdcard(avatarLocalPath) else null
    }

    @JvmOverloads
    fun cancel(mayInterruptIfRunning: Boolean = true): Boolean {
        val newlyCancelled = cancelled.compareAndSet(false, true)
        val current = activeJob
        activeJob = null
        current?.cancel()
        if (newlyCancelled && started.get() && completed.compareAndSet(false, true)) {
            scope.launch {
                callBack.OnAvatarLoadComplete(uri, null)
            }
        }
        return newlyCancelled
    }

    fun isCancelled(): Boolean = cancelled.get()

    companion object {
        private val TAG = ChangeAvatarLoadTask::class.java.simpleName
    }
}
