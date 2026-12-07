package com.magic.drawer.xposed;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.magic.drawer.DrawerConfig;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

/**
 * 魔法抽屉 —— LSPosed 模块入口（libxposed API 102）。
 *
 * 目标：在桌面的抽屉里实现视频中的 8 项效果。
 *
 * 策略（不依赖具体类名，靠反射扫描）：
 *   1. 遍历桌面进程里已加载的类，找出与"抽屉/图标/网格"相关的视图类
 *   2. 对候选方法挂 hook，在合适的时机把配置作用上去
 *   3. 同时改写桌面读取的 SharedPreferences 里的相关键
 *
 * 任何一步失败都只记日志，不抛异常。
 */
public class ModuleMain extends XposedModule {

    private DrawerConfig cfg;
    private Context ctx;
    private final List<String> hooked = new ArrayList<String>();

    @Override
    public void onModuleLoaded(XposedModuleInterface.ModuleLoadedParam p) {
        log("LOADED in " + p.getProcessName());
    }

    @Override
    public void onPackageReady(XposedModuleInterface.PackageReadyParam p) {
        String pkg = p.getPackageName();
        log("READY " + pkg);

        ctx = appContext();
        if (ctx == null) {
            log("no context");
            return;
        }

        SharedPreferences remote = null;
        try {
            remote = getRemotePreferences(DrawerConfig.PREFS);
        } catch (Throwable t) {
            log("remote prefs fail: " + t);
        }
        cfg = DrawerConfig.loadFrom(remote != null ? remote : DrawerConfig.sp(ctx));
        log("config " + cfg);

        // 1) 直接改桌面自己的 prefs（能生效的项）
        applyPrefs();

        // 2) 对已经加载的视图类挂 hook
        hookLoadedClasses(p.getClassLoader());
    }

    // ------------------------------------------------------------ prefs

    private void applyPrefs() {
        try {
            SharedPreferences lp = ctx.getSharedPreferences(
                    "/data/user_de/0/com.miui.home/shared_prefs/launcher_sharedpreference",
                    Context.MODE_PRIVATE);
            if (lp == null) return;
            SharedPreferences.Editor e = lp.edit();
            // 图标大小：60dp 对应约 0.75
            float scale = Math.max(0.3f, Math.min(1.2f, cfg.iconSizeDp / 80f));
            e.putFloat("icon_size_scale", scale);
            boolean ok = e.commit();
            log("prefs icon_size_scale=" + scale + " -> " + ok);
            if (ok) hooked.add("iconSize(prefs)");
        } catch (Throwable t) {
            log("applyPrefs fail: " + t);
        }
    }

    // ------------------------------------------------------------ hook

    private void hookLoadedClasses(ClassLoader cl) {
        // 进程里已加载的类：通过 ActivityThread 的 mAllApplications 拿不到全部，
        // 这里对常见的抽屉容器类名做定向尝试
        String[] drawerCandidates = {
                "com.miui.home.launcher.allapps.AllAppsContainerView",
                "com.miui.home.launcher.allapps.AllAppsRecyclerView",
                "com.android.launcher3.allapps.AllAppsContainerView",
                "com.android.launcher3.CellLayout",
                "com.android.launcher3.BubbleTextView",
                "com.miui.home.launcher.CellLayout",
                "com.miui.home.launcher.BubbleTextView",
                "com.miui.home.launcher.shortcut.ShortcutIcon",
        };
        for (String name : drawerCandidates) {
            Class<?> c = tryLoad(name, cl);
            if (c == null) continue;
            log("found class " + name);
            hookClass(c);
        }
        log("hook summary: " + hooked);
    }

    private Class<?> tryLoad(String name, ClassLoader cl) {
        try {
            return Class.forName(name, false, cl);
        } catch (Throwable t) {
            return null;
        }
    }

    private void hookClass(Class<?> c) {
        // 网格列数
        hookMethod(c, "setNumColumns", int.class);
        hookMethod(c, "setGridSize", int.class, int.class);
        // 视图填充后应用外观
        hookMethod(c, "onFinishInflate");
        hookMethod(c, "onMeasure", int.class, int.class);
        hookMethod(c, "onLayout", boolean.class, int.class, int.class, int.class, int.class);
    }

    private void hookMethod(Class<?> c, String name, Class<?>... params) {
        Method m;
        try {
            m = c.getDeclaredMethod(name, params);
            m.setAccessible(true);
        } catch (Throwable t) {
            return;
        }
        final String tag = c.getSimpleName() + "." + name;
        try {
            hook(m).intercept(chain -> {
                Object[] args = chain.getArgs().toArray();
                // 网格列数直接改写参数
                if ("setNumColumns".equals(name) && args.length == 1) {
                    args = new Object[]{cfg.columns};
                } else if ("setGridSize".equals(name) && args.length == 2) {
                    args = new Object[]{cfg.columns, args[1]};
                }
                Object r = chain.proceed(args);
                Object self = chain.getThisObject();
                if (self instanceof View) {
                    decorate((View) self);
                }
                return r;
            });
            hooked.add(tag);
            log("hooked " + tag);
        } catch (Throwable t) {
            log("hook " + tag + " failed: " + t);
        }
    }

    /** 把配置作用到视图上 */
    private void decorate(View v) {
        try {
            if (v instanceof TextView) {
                TextView tv = (TextView) v;
                tv.setTextColor(cfg.textColorValue(tv.getCurrentTextColor()));
                if (!cfg.showAppNames) tv.setVisibility(View.INVISIBLE);
                float px = cfg.iconSizeDp * ctx.getResources().getDisplayMetrics().density;
                ViewGroup.LayoutParams lp = tv.getLayoutParams();
                if (lp != null) {
                    lp.width = (int) px;
                    lp.height = (int) px;
                    tv.setLayoutParams(lp);
                }
            }
            // 抽屉容器：高度 / 背景
            if (v.getClass().getSimpleName().contains("AllApps")) {
                ViewGroup.LayoutParams lp = v.getLayoutParams();
                if (lp != null) {
                    lp.height = ctx.getResources().getDisplayMetrics().heightPixels
                            * cfg.windowHeight / 100;
                    v.setLayoutParams(lp);
                }
                if (cfg.background != null && !cfg.background.isEmpty()) {
                    android.graphics.drawable.Drawable d =
                            android.graphics.drawable.Drawable.createFromPath(cfg.background);
                    if (d != null) v.setBackground(d);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------ utils

    private void log(String m) {
        log(4, "MagicDrawer", m);
    }

    private Context appContext() {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object th = at.getMethod("currentActivityThread").invoke(null);
            Object app = at.getMethod("getApplication").invoke(th);
            if (app instanceof Context) return (Context) app;
            return (Context) at.getMethod("getSystemContext").invoke(th);
        } catch (Throwable t) {
            return null;
        }
    }
}