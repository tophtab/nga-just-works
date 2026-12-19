package gov.anzong.androidnga.base.logger

import android.util.Log

interface ILogger {

    fun d(tag: String?, msg: String?) {
        Log.d(tag, msg.orEmpty())
    }

    fun d(tag: String?, msg: String?, throwable: Throwable?) {
        Log.d(tag, msg.orEmpty(), throwable)
    }

    fun close() {}

    fun d(msg: Int) {
        d(TAG, msg.toString())
    }

    fun d(msg: Float) {
        d(TAG, msg.toString())
    }

    fun d(msg: Boolean) {
        d(TAG, msg.toString())
    }

    fun d(msg: String?) {
        d(TAG, msg)
    }

    fun d(throwable: Throwable?) {
        d(TAG, "", throwable)
    }

    fun d() {}

    companion object {
        const val TAG: String = "NGAClient"
    }
}
