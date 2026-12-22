package com.davidomke.duocycle;

import android.app.Application;

/**
 * v0.3.13: last-resort crash capture. If anything uncaught ever kills
 * the process again, the stack trace lands in SEND-ME.log first, so the
 * next report is evidence instead of a guess. Then the previous
 * handler runs as normal (system crash dialog etc.).
 */
public class DuoCycleApp extends Application {
    @Override public void onCreate() {
        super.onCreate();
        final Thread.UncaughtExceptionHandler prev =
                Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(
                new Thread.UncaughtExceptionHandler() {
                    @Override public void uncaughtException(Thread t, Throwable e) {
                        try { Store.logCrash(DuoCycleApp.this, t, e); }
                        catch (Throwable ignored) { }
                        if (prev != null) prev.uncaughtException(t, e);
                    }
                });
    }
}
