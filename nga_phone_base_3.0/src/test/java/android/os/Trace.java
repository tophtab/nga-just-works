package android.os;

/** JVM framework boundary: Compose's section tracing is unrelated to the measured UI effects. */
public final class Trace {
    public static void beginSection(String name) { }
    public static void endSection() { }
}
