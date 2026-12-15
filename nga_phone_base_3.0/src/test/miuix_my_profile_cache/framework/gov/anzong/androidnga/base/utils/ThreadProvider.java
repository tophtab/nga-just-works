package gov.anzong.androidnga.base.utils;

public class ThreadProvider {
    public static void runOnSingleThread(Runnable work) { work.run(); }
}
