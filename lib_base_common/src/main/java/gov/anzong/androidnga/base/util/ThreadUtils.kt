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
