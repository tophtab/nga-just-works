package com.justwen.androidnga.ui.compose.miuix

import android.app.Activity
import android.os.Build

/**
 * Miuix page transitions for Activities, matching Miuix NavDisplay: opening slides the new page in
 * from the right while the page underneath shifts a quarter to the left; going back reverses it,
 * left to right. Only the covered window dims against the black backdrop. Keep the foreground
 * opaque to avoid ghosting on HyperOS. Both tracks use the same 500 ms NavDisplay curve.
 *
 * overrideActivityTransition (API 34+) also drives the predictive back gesture, so the swipe
 * plays the same close animation as the gesture progresses.
 */
object MiuixTransitions {

    private var openEnter = 0
    private var openExit = 0
    private var closeEnter = 0
    private var closeExit = 0

    /** Called once by the application with its four animation resources. */
    fun register(openEnter: Int, openExit: Int, closeEnter: Int, closeExit: Int) {
        this.openEnter = openEnter
        this.openExit = openExit
        this.closeEnter = closeEnter
        this.closeExit = closeExit
    }

    /**
     * Applies the Miuix open/close transitions to [activity]; call from onCreate.
     *
     * The manifest themes carry windowIsTranslucent (for the classic swipe back), and the system
     * neither hides nor animates the page underneath a translucent activity, so the underlying
     * page would stay still instead of shifting left. [opaqueWindow] converts the activity to
     * opaque (API 30+) so both pages animate; pass false while an in-app swipe back needs the
     * page underneath to stay visible.
     */
    fun apply(activity: Activity, opaqueWindow: Boolean = true, legacyOpenHandled: Boolean = false) {
        if (opaqueWindow && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            activity.setTranslucent(false)
        }
        if (openEnter == 0) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            activity.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN, openEnter, openExit)
            activity.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, closeEnter, closeExit)
        } else if (!legacyOpenHandled) {
            applyLegacyOpen(activity)
        }
    }

    /** The launching window owns the one-shot override immediately after startActivityForResult. */
    @Suppress("DEPRECATION")
    fun applyLegacyOpen(activity: Activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE && openEnter != 0) {
            activity.overridePendingTransition(openEnter, openExit)
        }
    }

    /** Pre-34 back transition; on 34+ the CLOSE override from [apply] already covers it. */
    fun applyClose(activity: Activity) {
        if (openEnter == 0 || Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        @Suppress("DEPRECATION")
        activity.overridePendingTransition(closeEnter, closeExit)
    }
}
