package com.flymetakeover.module.core;

import android.util.Log;

import java.util.HashSet;
import java.util.Set;

public final class Dbg {
    public static final String TAG = "FlymeTakeover";
    private static final Set<String> ONCE = new HashSet<String>();

    private Dbg() {
    }

    public static void i(String stage, String msg) {
        Log.i(TAG, "[" + stage + "] " + msg);
    }

    public static void w(String stage, String msg) {
        Log.w(TAG, "[" + stage + "] " + msg);
    }

    public static void e(String stage, String msg, Throwable t) {
        Log.e(TAG, "[" + stage + "] " + msg, t);
    }

    public static void once(String key, String stage, String msg) {
        synchronized (ONCE) {
            if (!ONCE.add(key)) return;
        }
        i(stage, msg);
    }
}