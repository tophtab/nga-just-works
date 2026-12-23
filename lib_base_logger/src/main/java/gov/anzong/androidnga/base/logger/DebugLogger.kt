package gov.anzong.androidnga.base.logger

import android.util.Log

open class DebugLogger : ILogger {

    override fun d(tag: String?, msg: String?) {
        val finalMsg = addMethodLine(msg)
        Log.d(ILogger.TAG, finalMsg)
    }

    override fun d() {
        val finalMsg = addMethodLine("")
        Log.d(ILogger.TAG, finalMsg)
    }

    override fun d(msg: Float) {
        val finalMsg = addMethodLine(msg.toString())
        Log.d(ILogger.TAG, finalMsg)
    }

    override fun d(msg: Boolean) {
        val finalMsg = addMethodLine(msg.toString())
        Log.d(ILogger.TAG, finalMsg)
    }

    override fun d(msg: Int) {
        val finalMsg = addMethodLine(msg.toString())
        Log.d(ILogger.TAG, finalMsg)
    }

    protected open fun addMethodLine(msg: String?): String {
        var finalMsg = ""
        val elements = Thread.currentThread().stackTrace
        if (elements.size < STACK_LENGTH) {
            finalMsg = "Stack to shallow"
        } else {
            try {
                val element = elements[STACK_LENGTH]
                val fullClassName = element.className
                val className = fullClassName.substring(fullClassName.lastIndexOf('.') + 1)
                val methodName = element.methodName
                val lineNumber = element.lineNumber
                finalMsg = "$className.$methodName():$lineNumber $msg"
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        return finalMsg
    }

    companion object {
        private const val STACK_LENGTH = 6
    }
}
