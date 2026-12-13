package android.os;
public final class SystemClock {
    public static long now = 1_000_000L;
    public static long elapsedRealtimeNanos() { return now; }
    public static long elapsedRealtime() { return now / 1_000_000L; }
}