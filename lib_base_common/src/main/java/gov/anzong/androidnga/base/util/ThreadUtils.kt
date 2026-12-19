package gov.anzong.androidnga.base.util

import android.os.Handler
import android.os.Looper
import java.util.concurrent.LinkedBlockingDeque
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * @author yangyihang
 */
object ThreadUtils {

    private val sHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var sThreadPoolExecutor: ThreadPoolExecutor? = null

    @JvmStatic
    fun isMainThread(): Boolean {
        return Thread.currentThread() === Looper.getMainLooper().thread
    }

    @JvmStatic
    fun postOnMainThread(runnable: Runnable) {
        postOnMainThreadDelay(runnable, 0)
    }

    @JvmStatic
    fun postOnMainThreadDelay(runnable: Runnable, delay: Long) {
        sHandler.postDelayed(runnable, delay)
    }

    @JvmStatic
    fun runOnMainThread(runnable: Runnable) {
        if (isMainThread()) {
            runnable.run()
        } else {
            sHandler.post(runnable)
        }
    }

    @JvmStatic
    fun hasRunnable(runnable: Runnable): Boolean {
        return sHandler.hasCallbacks(runnable)
    }

    @JvmStatic
    fun removeRunnable(runnable: Runnable) {
        sHandler.removeCallbacks(runnable)
    }

    @JvmStatic
    fun postOnSubThread(runnable: Runnable) {
        var executor = sThreadPoolExecutor
        if (executor == null) {
            executor = ThreadPoolExecutor(
                0,
                3,
                60,
                TimeUnit.SECONDS,
                LinkedBlockingDeque(),
                ThreadFactory { r -> Thread(r) }
            )
            sThreadPoolExecutor = executor
        }
        executor.execute(runnable)
    }
}
