package gov.anzong.androidnga.base.util

import android.os.Handler
import android.os.Looper
import java.util.concurrent.LinkedBlockingDeque
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * @author yangyihang
 */
object ThreadUtils {

    private const val SUB_THREAD_POOL_SIZE = 3
    private const val SUB_THREAD_KEEP_ALIVE_SECONDS = 60L
    private const val SUB_THREAD_NAME_PREFIX = "nga-subthread-"

    private val sHandler: Handler by lazy {
        Handler(Looper.getMainLooper())
    }

    @Volatile
    private var sThreadPoolExecutor: ThreadPoolExecutor? = null

    fun isMainThread(): Boolean {
        return Thread.currentThread() === Looper.getMainLooper().thread
    }

    fun postOnMainThread(runnable: Runnable) {
        postOnMainThreadDelay(runnable, 0)
    }

    fun postOnMainThreadDelay(runnable: Runnable, delay: Long) {
        sHandler.postDelayed(runnable, delay)
    }

    fun runOnMainThread(runnable: Runnable) {
        if (isMainThread()) {
            runnable.run()
        } else {
            sHandler.post(runnable)
        }
    }

    fun hasRunnable(runnable: Runnable): Boolean {
        return sHandler.hasCallbacks(runnable)
    }

    fun removeRunnable(runnable: Runnable) {
        sHandler.removeCallbacks(runnable)
    }

    internal fun getSubThreadExecutor(): ThreadPoolExecutor {
        sThreadPoolExecutor?.let { return it }
        return synchronized(this) {
            sThreadPoolExecutor ?: createSubThreadExecutor().also {
                sThreadPoolExecutor = it
            }
        }
    }

    private fun createSubThreadExecutor(): ThreadPoolExecutor {
        val threadNumber = AtomicInteger(1)
        return ThreadPoolExecutor(
            SUB_THREAD_POOL_SIZE,
            SUB_THREAD_POOL_SIZE,
            SUB_THREAD_KEEP_ALIVE_SECONDS,
            TimeUnit.SECONDS,
            LinkedBlockingDeque(),
            ThreadFactory { r ->
                Thread(r, "$SUB_THREAD_NAME_PREFIX${threadNumber.getAndIncrement()}")
            }
        ).apply {
            allowCoreThreadTimeOut(true)
        }
    }

    fun postOnSubThread(runnable: Runnable) {
        getSubThreadExecutor().execute(runnable)
    }
}
