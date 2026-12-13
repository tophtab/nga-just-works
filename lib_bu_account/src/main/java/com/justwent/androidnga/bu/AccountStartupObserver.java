package com.justwent.androidnga.bu;

import android.os.SystemClock;
import android.util.Log;

/** Debug-only startup timing shared by the account module without exposing account contents. */
public final class AccountStartupObserver {
    private static final String TAG = "NGA_STARTUP";
    private static boolean enabled;
    private static long startupStarted;
    private static long databaseFirstUseStarted;
    private static boolean databaseOpenReported;

    private AccountStartupObserver() { }

    public static synchronized void begin(boolean isEnabled) {
        enabled = isEnabled;
        startupStarted = isEnabled ? SystemClock.elapsedRealtimeNanos() : 0L;
        databaseFirstUseStarted = 0L;
        databaseOpenReported = false;
    }

    /** Natural first use through Room onOpen; unknown opening start is reported as -1. */
    public static synchronized void firstDatabaseOpened() {
        if (!enabled || databaseOpenReported) return;
        databaseOpenReported = true;
        long now = SystemClock.elapsedRealtimeNanos();
        long openedIn = databaseFirstUseStarted == 0L ? -1L : now - databaseFirstUseStarted;
        Log.i(TAG, "firstDatabaseOpenNs=" + openedIn
                + " afterStartupNs=" + (startupStarted == 0L ? -1L : now - startupStarted));
    }

    public static synchronized void firstDatabaseUseStarted() {
        if (enabled && !databaseOpenReported && databaseFirstUseStarted == 0L) {
            databaseFirstUseStarted = SystemClock.elapsedRealtimeNanos();
        }
    }

    public static synchronized long accountInitializationStarted() {
        return enabled ? SystemClock.elapsedRealtimeNanos() : 0L;
    }

    public static synchronized void accountInitializationFinished(long started) {
        if (enabled && started != 0L) {
            Log.i(TAG, "accountInitializationNs=" + (SystemClock.elapsedRealtimeNanos() - started));
        }
    }

    public static synchronized long accountReadStarted() {
        return enabled ? SystemClock.elapsedRealtimeNanos() : 0L;
    }

    public static synchronized void accountReadFinished(long started) {
        if (enabled && started != 0L) {
            Log.i(TAG, "accountReadNs=" + (SystemClock.elapsedRealtimeNanos() - started));
        }
    }
}
