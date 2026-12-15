package com.justwent.androidnga.bu;

public class AccountStartupObserver {
    public static long accountInitializationStarted() { return 0L; }
    public static void accountInitializationFinished(long started) {}
    public static long accountReadStarted() { return 0L; }
    public static void accountReadFinished(long started) {}
    public static void firstDatabaseUseStarted() {}
}
