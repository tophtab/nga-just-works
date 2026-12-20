package android.os

/** JVM framework stub so Compose section tracing is a no-op in unit tests. */
object Trace {
    @JvmStatic fun beginSection(name: String) {}
    @JvmStatic fun endSection() {}
}
