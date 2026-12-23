package gov.anzong.androidnga.base.logger

object Logger {

    private var sLoggerDelegate: ILogger = ReleaseLogger()

    private var sBuildDebugMode: Boolean = false

    fun setBuildDebugMode(buildDebugMode: Boolean) {
        sBuildDebugMode = buildDebugMode
        initLogger()
    }

    fun setLogger(logger: ILogger?) {
        sLoggerDelegate.close()
        sLoggerDelegate = logger ?: DebugLogger()
    }

    private fun initLogger() {
        sLoggerDelegate = if (sBuildDebugMode) {
            DebugLogger()
        } else {
            ReleaseLogger()
        }
    }

    fun d(tag: String?, msg: String?, t: Throwable?) {
        sLoggerDelegate.d(tag, msg, t)
    }

    fun d(tag: String?, msg: String?) {
        sLoggerDelegate.d(tag, msg)
    }

    fun d(msg: String?) {
        sLoggerDelegate.d(msg)
    }

    fun d(msg: Int) {
        sLoggerDelegate.d(msg)
    }

    fun d(msg: Float) {
        sLoggerDelegate.d(msg)
    }

    fun d(msg: Boolean) {
        sLoggerDelegate.d(msg)
    }

    fun d(throwable: Throwable?) {
        sLoggerDelegate.d(throwable)
    }

    fun d() {
        sLoggerDelegate.d()
    }
}
