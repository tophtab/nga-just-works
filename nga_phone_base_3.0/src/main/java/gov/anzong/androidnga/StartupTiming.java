package gov.anzong.androidnga;

import android.app.Activity;
import android.os.SystemClock;
import android.os.Trace;
import android.util.Log;
import android.view.View;
import android.view.ViewTreeObserver;

/** Debug observability only: no waits, disk writes, listeners after the first main frame, or PII. */
public final class StartupTiming {
    private static long started;
    private static long applicationReady;
    private static boolean firstFrame;

    private StartupTiming() { }

    public static void begin() {
        if (BuildConfig.DEBUG) started = SystemClock.elapsedRealtimeNanos();
    }
    public static void stage(String label, Runnable work) {
        long before = BuildConfig.DEBUG ? SystemClock.elapsedRealtimeNanos() : 0;
        Trace.beginSection("NGA startup " + label);
        try { work.run(); } finally {
            Trace.endSection();
            if (BuildConfig.DEBUG) Log.i("NGA_STARTUP", "stage=" + label + " nanos=" + (SystemClock.elapsedRealtimeNanos() - before));
        }
    }
    public static void applicationReady() {
        if (!BuildConfig.DEBUG) return;
        applicationReady = SystemClock.elapsedRealtimeNanos();
        Log.i("NGA_STARTUP", "applicationReadyNs=" + (applicationReady - started));
    }
    public static void observeFirstMainDraw(Activity activity) {
        if (!BuildConfig.DEBUG || firstFrame || started == 0) return;
        View view = activity.getWindow().getDecorView();
        view.getViewTreeObserver().addOnDrawListener(new ViewTreeObserver.OnDrawListener() {
            boolean delivered;
            @Override public void onDraw() {
                if (delivered) return;
                delivered = true;
                view.post(() -> {
                    if (view.getViewTreeObserver().isAlive()) view.getViewTreeObserver().removeOnDrawListener(this);
                    if (firstFrame) return;
                    firstFrame = true;
                    long draw = SystemClock.elapsedRealtimeNanos();
                    Log.i("NGA_STARTUP", "firstMainDrawNs=" + (draw - started)
                            + " afterApplicationNs=" + (draw - applicationReady)
                            + " processAgeMs=" + (SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime()));
                });
            }
        });
    }
}
