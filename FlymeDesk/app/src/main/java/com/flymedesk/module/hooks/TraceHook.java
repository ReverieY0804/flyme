package com.flymedesk.module.hooks;

import android.app.Activity;
import android.app.Application;
import android.content.Context;

import com.flymedesk.module.core.Dbg;
import com.flymedesk.module.core.LauncherDiscovery;
import com.flymedesk.module.core.Settings;

import java.lang.reflect.Field;

import io.github.libxposed.api.XposedInterface;

/**
 * 类名探针：把当前桌面进程里真实的类名/方法名打印出来，用于校准新版本 Flyme。
 *
 * 输出示例（logcat -s FlymeDesk）：
 *   [TRACE] Activity: com.meizu.flyme.launcher.Launcher@1a2b3c
 *   [TRACE]   method: onCreate(Bundle)
 *   [TRACE] ViewGroup: com.meizu.flyme.launcher.view.CellLayout
 *
 * 用户把 TRACE 结果贴回来，就能把 DrawerHook 里的候选类名替换成真实类名。
 */
public final class TraceHook {

    private TraceHook() {
    }

    public static void install(XposedInterface xposed, ClassLoader cl, Settings settings, Context host) {
        boolean debug = settings.getBool("trace_enabled", true);
        if (!debug) return;
        try {
            Class<?> at = Class.forName("android.app.ActivityThread", false, cl);
            java.lang.reflect.Method current = at.getMethod("currentActivityThread");
            Object thread = current.invoke(null);
            java.lang.reflect.Method getApp = at.getMethod("getApplication");
            Object app = getApp.invoke(thread);
            if (app instanceof Application) {
                ((Application) app).registerActivityLifecycleCallbacks(
                        new Application.ActivityLifecycleCallbacks() {
                            @Override
                            public void onActivityCreated(Activity a, android.os.Bundle b) {
                                trace(a);
                            }

                            @Override public void onActivityStarted(Activity a) { }
                            @Override public void onActivityResumed(Activity a) { }
                            @Override public void onActivityPaused(Activity a) { }
                            @Override public void onActivityStopped(Activity a) { }
                            @Override public void onActivitySaveInstanceState(Activity a, android.os.Bundle b) { }
                            @Override public void onActivityDestroyed(Activity a) { }
                        });
                Dbg.i("TRACE", "activity tracer installed in " + host.getPackageName());
            }
        } catch (Throwable t) {
            Dbg.w("TRACE", "install failed: " + t);
        }
    }

    private static void trace(Activity a) {
        Dbg.i("TRACE", "Activity: " + a.getClass().getName());
        try {
            dumpClass(a.getClass());
        } catch (Throwable t) {
            Dbg.w("TRACE", "dump failed: " + t);
        }
    }

    private static void dumpClass(Class<?> c) {
        int depth = 0;
        while (c != null && c != Object.class && !c.getName().startsWith("android.") && depth < 4) {
            for (java.lang.reflect.Method m : c.getDeclaredMethods()) {
                if (java.lang.reflect.Modifier.isStatic(m.getModifiers())) continue;
                if (m.isSynthetic() || m.isBridge()) continue;
                Dbg.i("TRACE", "  " + c.getSimpleName() + "#" + m.getName() + "(" + m.getParameterCount() + ")");
            }
            c = c.getSuperclass();
            depth++;
        }
    }

    /** 用户手动触发：把桌面进程里的关键类全部列一遍（写进日志方便一起发出来） */
    public static void dumpLauncherClasses(ClassLoader cl, String pkg) {
        Dbg.i("TRACE", "=== dump for " + pkg + " (loader " + cl + ") ===");
        for (String cn : new String[]{"com.android.launcher3.BaseActivity",
                "com.android.launcher3.Launcher",
                "com.android.launcher3.allapps.AllAppsContainer",
                "com.android.launcher3.CellLayout"}) {
            try {
                Class<?> c = Class.forName(cn, false, cl);
                Dbg.i("TRACE", "found " + cn);
            } catch (Throwable ignored) {
            }
        }
    }
}