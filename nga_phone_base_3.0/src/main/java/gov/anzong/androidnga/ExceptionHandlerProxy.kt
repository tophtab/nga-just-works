package gov.anzong.androidnga

import android.os.DeadSystemException
import android.os.Process
import java.lang.Thread.UncaughtExceptionHandler
import java.util.concurrent.TimeoutException

/**
 * UncaughtException处理类,当程序发生Uncaught异常的时候,有该类
 * 来接管程序,并记录 发送错误报告.
 */
class ExceptionHandlerProxy(
    private val origExceptionHandler: UncaughtExceptionHandler?,
) : UncaughtExceptionHandler {

    /**
     * 当UncaughtException发生时会转入该函数来处理
     */
    override fun uncaughtException(thread: Thread, ex: Throwable) {
        if ((ex is TimeoutException && thread.name == "FinalizerWatchdogDaemon") ||
            (ex is IllegalStateException && thread.name == "GoogleApiHandler")
        ) {
            return
        }

        if (origExceptionHandler == null || ex is DeadSystemException) {
            Process.killProcess(Process.myPid())
        } else {
            origExceptionHandler.uncaughtException(thread, ex)
        }
    }
}
