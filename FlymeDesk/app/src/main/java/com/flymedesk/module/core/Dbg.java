package com.flymedesk.module.core;

import android.util.Log;

import java.util.HashSet;
import java.util.Set;

/**
 * 统一日志：默认写 logcat（tag = FlymeDesk），并可选把最后 N 条写进模块私有文件，
 * 方便用户导出给开发者校准新版本 Flyme。
 */
public final class Dbg {

    public static final String TAG = "FlymeDesk";
    private static final Set<String> ONCE = new HashSet<String>();
    private static volatile boolean verbose = true;

    private Dbg() {
    }

    public static void setVerbose(boolean v) {
        verbose = v;
    }

    public static void i(String stage, String msg) {
        if (!verbose) return;
        Log.i(TAG, "[" + stage + "] " + msg);
    }

    public static void w(String stage, String msg) {
        Log.w(TAG, "[" + stage + "] " + msg);
    }

    public static void e(String stage, String msg, Throwable t) {
        Log.e(TAG, "[" + stage + "] " + msg, t);
    }

    /** 只打印一次，避免某个 hook 每帧刷屏 */
    public static void once(String key, String stage, String msg) {
        synchronized (ONCE) {
            if (!ONCE.add(key)) return;
        }
        i(stage, msg);
    }

    /** 用于日志里区分不同 Flyme 版本 */
    public static String flymeVersion() {
        try {
            Class<?> c = Class.forName("android.os.SystemProperties");
            java.lang.reflect.Method get = c.getMethod("get", String.class, String.class);
            return String.valueOf(get.invoke(null, "ro.build.display.id", "unknown"));
        } catch (Throwable t) {
            return "unknown";
        }
    }
}