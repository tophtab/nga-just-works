package gov.anzong.androidnga;

import android.app.Activity;
import android.os.SystemClock;
import android.os.Trace;
import android.util.Log;

import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

/** Debug observability only: one-shot listeners, no waits, disk writes, or PII. */
public final class StartupTiming {
    private static long started;
    private static long applicationReady;
    private static boolean firstFrame;
    private static long firstMainDrawAt;
    private static boolean interactiveReady;

    public interface InteractiveReadinessGate {
        boolean isReady();
    }

    private StartupTiming() { }

    public static void begin() {
        if (BuildConfig.DEBUG) started = SystemClock.elapsedRealtimeNanos();
    }
    public static void stage(String label, Runnable work) {
        if (!BuildConfig.DEBUG) {
            work.run();
            return;
        }
        long before = SystemClock.elapsedRealtimeNanos();
        Trace.beginSection("NGA startup " + label);
        try { work.run(); } finally {
            Trace.endSection();
            Log.i("NGA_STARTUP", "stage=" + label + " nanos=" + (SystemClock.elapsedRealtimeNanos() - before));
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
                final long draw = SystemClock.elapsedRealtimeNanos();
                if (firstMainDrawAt == 0) firstMainDrawAt = draw;
                view.post(() -> {
                    if (view.getViewTreeObserver().isAlive()) view.getViewTreeObserver().removeOnDrawListener(this);
                    if (firstFrame) return;
                    firstFrame = true;
                    Log.i("NGA_STARTUP", "firstMainDrawNs=" + (draw - started)
                            + " afterApplicationNs=" + (applicationReady == 0 ? -1 : draw - applicationReady)
                            + " processAgeMs=" + (SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime()));
                });
            }
        });
    }

    /**
     * Observes a resumed, focused, non-modal root; this is not proof of input handling,
     * completed Compose content, splash dismissal, or fully presented pixels.
     */
    public static void observeMainInteractiveReady(Activity activity, InteractiveReadinessGate gate) {
        if (!BuildConfig.DEBUG || interactiveReady || started == 0) return;
        final View decor = activity.getWindow().getDecorView();
        final View content = activity.findViewById(android.R.id.content);
        if (content == null) return;
        if (!(content instanceof ViewGroup)) return;
        final ViewGroup contentGroup = (ViewGroup) content;
        final ViewTreeObserver observer = decor.getViewTreeObserver();
        observer.addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            private boolean callbackQueued;

            @Override public boolean onPreDraw() {
                if (interactiveReady) {
                    if (observer.isAlive()) observer.removeOnPreDrawListener(this);
                    return true;
                }
                if (activity.isFinishing()) {
                    if (observer.isAlive()) observer.removeOnPreDrawListener(this);
                    return true;
                }
                if (callbackQueued || !gate.isReady() || contentGroup.getChildCount() == 0 || !content.isShown()
                        || !decor.hasWindowFocus() || !activity.hasWindowFocus()) {
                    return true;
                }
                callbackQueued = true;
                decor.post(() -> {
                    callbackQueued = false;
                    if (interactiveReady || activity.isFinishing()) {
                        if (observer.isAlive()) observer.removeOnPreDrawListener(this);
                        return;
                    }
                    if (!gate.isReady() || contentGroup.getChildCount() == 0 || !content.isShown()
                            || !decor.hasWindowFocus() || !activity.hasWindowFocus()) return;
                    if (observer.isAlive()) observer.removeOnPreDrawListener(this);
                    interactiveReady = true;
                    long ready = SystemClock.elapsedRealtimeNanos();
                    Log.i("NGA_STARTUP", "mainInteractionEligibleNs=" + (ready - started)
                            + " afterFirstMainDrawNs=" + (firstMainDrawAt == 0 ? -1 : ready - firstMainDrawAt)
                            + " afterApplicationNs=" + (applicationReady == 0 ? -1 : ready - applicationReady));
                    Log.i("NGA_STARTUP", "mainInteractiveReady=unmeasured reason=root-eligibility-only");
                });
                return true;
            }
        });
    }
}
