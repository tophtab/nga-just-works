package gov.anzong.androidnga

import android.app.Activity
import android.os.Process
import android.os.SystemClock
import android.os.Trace
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver

/** Debug observability only: one-shot listeners, no waits, disk writes, or PII. */
object StartupTiming {
    private var started = 0L
    private var applicationReady = 0L
    private var firstFrame = false
    private var firstMainDrawAt = 0L
    private var interactiveReady = false

    fun interface InteractiveReadinessGate {
        fun isReady(): Boolean
    }

    @JvmStatic
    fun begin() {
        if (BuildConfig.DEBUG) started = SystemClock.elapsedRealtimeNanos()
    }

    @JvmStatic
    fun stage(label: String, work: Runnable) {
        if (!BuildConfig.DEBUG) {
            work.run()
            return
        }
        val before = SystemClock.elapsedRealtimeNanos()
        Trace.beginSection("NGA startup $label")
        try {
            work.run()
        } finally {
            Trace.endSection()
            Log.i("NGA_STARTUP", "stage=$label nanos=${SystemClock.elapsedRealtimeNanos() - before}")
        }
    }

    @JvmStatic
    fun applicationReady() {
        if (!BuildConfig.DEBUG) return
        applicationReady = SystemClock.elapsedRealtimeNanos()
        Log.i("NGA_STARTUP", "applicationReadyNs=${applicationReady - started}")
    }

    @JvmStatic
    fun observeFirstMainDraw(activity: Activity) {
        if (!BuildConfig.DEBUG || firstFrame || started == 0L) return
        val view: View = activity.window.decorView
        view.viewTreeObserver.addOnDrawListener(object : ViewTreeObserver.OnDrawListener {
            private var delivered = false

            override fun onDraw() {
                if (delivered) return
                delivered = true
                val draw = SystemClock.elapsedRealtimeNanos()
                if (firstMainDrawAt == 0L) firstMainDrawAt = draw
                view.post {
                    if (view.viewTreeObserver.isAlive) view.viewTreeObserver.removeOnDrawListener(this)
                    if (firstFrame) return@post
                    firstFrame = true
                    Log.i(
                        "NGA_STARTUP",
                        "firstMainDrawNs=${draw - started}" +
                            " afterApplicationNs=${if (applicationReady == 0L) -1 else draw - applicationReady}" +
                            " processAgeMs=${SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()}",
                    )
                }
            }
        })
    }

    /**
     * Observes a resumed, focused, non-modal root; this is not proof of input handling,
     * completed Compose content, splash dismissal, or fully presented pixels.
     */
    @JvmStatic
    fun observeMainInteractiveReady(activity: Activity, gate: InteractiveReadinessGate) {
        if (!BuildConfig.DEBUG || interactiveReady || started == 0L) return
        val decor = activity.window.decorView
        val content = activity.findViewById<View>(android.R.id.content) ?: return
        val contentGroup = content as? ViewGroup ?: return
        val observer = decor.viewTreeObserver
        observer.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            private var callbackQueued = false

            override fun onPreDraw(): Boolean {
                if (interactiveReady) {
                    if (observer.isAlive) observer.removeOnPreDrawListener(this)
                    return true
                }
                if (activity.isFinishing) {
                    if (observer.isAlive) observer.removeOnPreDrawListener(this)
                    return true
                }
                if (callbackQueued || !gate.isReady() || contentGroup.childCount == 0 || !content.isShown ||
                    !decor.hasWindowFocus() || !activity.hasWindowFocus()
                ) {
                    return true
                }
                callbackQueued = true
                decor.post {
                    callbackQueued = false
                    if (interactiveReady || activity.isFinishing) {
                        if (observer.isAlive) observer.removeOnPreDrawListener(this)
                        return@post
                    }
                    if (!gate.isReady() || contentGroup.childCount == 0 || !content.isShown ||
                        !decor.hasWindowFocus() || !activity.hasWindowFocus()
                    ) return@post
                    if (observer.isAlive) observer.removeOnPreDrawListener(this)
                    interactiveReady = true
                    val ready = SystemClock.elapsedRealtimeNanos()
                    Log.i(
                        "NGA_STARTUP",
                        "mainInteractionEligibleNs=${ready - started}" +
                            " afterFirstMainDrawNs=${if (firstMainDrawAt == 0L) -1 else ready - firstMainDrawAt}" +
                            " afterApplicationNs=${if (applicationReady == 0L) -1 else ready - applicationReady}",
                    )
                    Log.i("NGA_STARTUP", "mainInteractiveReady=unmeasured reason=root-eligibility-only")
                }
                return true
            }
        })
    }
}
