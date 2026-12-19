package gov.anzong.androidnga.common.util

import android.util.Log

/**
 * 带开关的Log
 * Created by elrond on 2017/9/4.
 */
object NLog {

    private var sDebugMode: Boolean = false

    const val TAG = "NGAClient"

    @JvmStatic
    fun setDebug(debug: Boolean) {
        sDebugMode = debug
    }

    @JvmStatic
    fun v(tag: String?, msg: String?): Int {
        return if (sDebugMode) {
            Log.v(tag, msg ?: "null")
        } else {
            0
        }
    }

    @JvmStatic
    fun d(tag: String?, msg: String?): Int {
        return if (sDebugMode) {
            Log.d(tag, msg ?: "null")
        } else {
            0
        }
    }

    @JvmStatic
    fun i(tag: String?, msg: String?): Int {
        return if (sDebugMode) {
            Log.i(tag, msg ?: "null")
        } else {
            0
        }
    }

    @JvmStatic
    fun w(tag: String?, msg: String?): Int {
        return if (sDebugMode) {
            Log.w(tag, msg ?: "null")
        } else {
            0
        }
    }

    @JvmStatic
    fun e(tag: String?, msg: String?): Int {
        return Log.e(tag, msg ?: "null")
    }

    @JvmStatic
    fun e(msg: String?) {
        if (msg != null) {
            Log.e(TAG, msg)
        }
    }

    @JvmStatic
    fun e(tag: String?, msg: String?, throwable: Throwable?): Int {
        return if (sDebugMode) {
            Log.e(tag, msg, throwable)
        } else {
            0
        }
    }

    @JvmStatic
    fun getStackTraceString(throwable: Throwable?): String {
        return Log.getStackTraceString(throwable)
    }

    // 可以打印行数
    @JvmStatic
    fun d(msg: Any?) {
        if (sDebugMode) {
            val elements = Thread.currentThread().stackTrace
            if (elements.size < 3) {
                Log.e(TAG, "Stack to shallow")
            } else {
                try {
                    val fullClassName = elements[3].className
                    val className = fullClassName.substring(fullClassName.lastIndexOf('.') + 1)
                    val methodName = elements[3].methodName
                    val lineNumber = elements[3].lineNumber
                    Log.d(TAG, "$className.$methodName():$lineNumber $msg")
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }

    @JvmStatic
    fun print(throwable: Throwable?) {
        if (sDebugMode) {
            val msg = Log.getStackTraceString(throwable)
            Log.w(TAG, msg)
        }
    }

    @JvmStatic
    fun d() {
        if (sDebugMode) {
            val elements = Thread.currentThread().stackTrace
            if (elements.size < 3) {
                Log.e(TAG, "Stack to shallow")
            } else {
                try {
                    val fullClassName = elements[3].className
                    val className = fullClassName.substring(fullClassName.lastIndexOf('.') + 1)
                    val methodName = elements[3].methodName
                    val lineNumber = elements[3].lineNumber
                    Log.d(TAG, "$className.$methodName():$lineNumber")
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }
}
