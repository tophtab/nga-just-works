package gov.anzong.androidnga.base.logger

object Logger {

    private var sLoggerDelegate: ILogger = ReleaseLogger()

    private var sBuildDebugMode: Boolean = false

    @JvmStatic
    fun setBuildDebugMode(buildDebugMode: Boolean) {
        sBuildDebugMode = buildDebugMode
        initLogger()
    }

    @JvmStatic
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

    @JvmStatic
    fun d(tag: String?, msg: String?, t: Throwable?) {
        sLoggerDelegate.d(tag, msg, t)
    }

    @JvmStatic
    fun d(tag: String?, msg: String?) {
        sLoggerDelegate.d(tag, msg)
    }

    @JvmStatic
    fun d(msg: String?) {
        sLoggerDelegate.d(msg)
    }

    @JvmStatic
    fun d(msg: Int) {
        sLoggerDelegate.d(msg)
    }

    @JvmStatic
    fun d(msg: Float) {
        sLoggerDelegate.d(msg)
    }

    @JvmStatic
    fun d(msg: Boolean) {
        sLoggerDelegate.d(msg)
    }

    @JvmStatic
    fun d(throwable: Throwable?) {
        sLoggerDelegate.d(throwable)
    }

    @JvmStatic
    fun d() {
        sLoggerDelegate.d()
    }
}
