package com.justwent.androidnga.bu

import android.os.SystemClock
import android.util.Log

/** Debug-only startup timing shared by the account module without exposing account contents. */
object AccountStartupObserver {
    private const val TAG = "NGA_STARTUP"
    private var enabled = false
    private var startupStarted = 0L
    private var databaseFirstUseStarted = 0L
    private var databaseOpenReported = false

    @JvmStatic
    @Synchronized
    fun begin(isEnabled: Boolean) {
        enabled = isEnabled
        startupStarted = if (isEnabled) SystemClock.elapsedRealtimeNanos() else 0L
        databaseFirstUseStarted = 0L
        databaseOpenReported = false
    }

    /** Natural first use through Room onOpen; unknown opening start is reported as -1. */
    @JvmStatic
    @Synchronized
    fun firstDatabaseOpened() {
        if (!enabled || databaseOpenReported) return
        databaseOpenReported = true
        val now = SystemClock.elapsedRealtimeNanos()
        val openedIn = if (databaseFirstUseStarted == 0L) -1L else now - databaseFirstUseStarted
        val afterStartup = if (startupStarted == 0L) -1L else now - startupStarted
        Log.i(TAG, "firstDatabaseOpenNs=$openedIn afterStartupNs=$afterStartup")
    }

    @JvmStatic
    @Synchronized
    fun firstDatabaseUseStarted() {
        if (enabled && !databaseOpenReported && databaseFirstUseStarted == 0L) {
            databaseFirstUseStarted = SystemClock.elapsedRealtimeNanos()
        }
    }

    @JvmStatic
    @Synchronized
    fun accountInitializationStarted(): Long {
        return if (enabled) SystemClock.elapsedRealtimeNanos() else 0L
    }

    @JvmStatic
    @Synchronized
    fun accountInitializationFinished(started: Long) {
        if (enabled && started != 0L) {
            Log.i(TAG, "accountInitializationNs=${SystemClock.elapsedRealtimeNanos() - started}")
        }
    }

    @JvmStatic
    @Synchronized
    fun accountReadStarted(): Long {
        return if (enabled) SystemClock.elapsedRealtimeNanos() else 0L
    }

    @JvmStatic
    @Synchronized
    fun accountReadFinished(started: Long) {
        if (enabled && started != 0L) {
            Log.i(TAG, "accountReadNs=${SystemClock.elapsedRealtimeNanos() - started}")
        }
    }
}
