package com.flymetakeover.module.xposed;

import android.app.Application;
import android.content.Context;

import com.flymetakeover.module.core.Config;
import com.flymetakeover.module.core.Dbg;
import com.flymetakeover.module.core.Launchers;
import com.flymetakeover.module.hooks.DisableFlymeHook;
import com.flymetakeover.module.hooks.HomeRedirectHook;
import com.flymetakeover.module.hooks.ThemeBridgeHook;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

/**
 * 模块 ②：第三方桌面接管 Flyme。
 *
 * 作用域建议勾选：
 *   - 第三方桌面（com.miui.home / com.teslacoilsw.launcher / ...）
 *   - 系统框架 android（可选，用于 Home 重定向）
 *
 * 生命周期里做的事：
 *   system_server   -> 装 Home 重定向（可选）
 *   第三方桌面进程  -> 装主题/图标桥
 */
public class ModuleMain extends XposedModule {

    private Config cfg;

    @Override
    public void onModuleLoaded(XposedModuleInterface.ModuleLoadedParam param) {
        Dbg.i("LIFECYCLE", "loaded in " + param.getProcessName() + " systemServer=" + param.isSystemServer());
    }

    @Override
    public void onSystemServerStarting(XposedModuleInterface.SystemServerStartingParam param) {
        Settings s = new Settings(this);
        String target = s.getString(Config.KEY_TARGET_PKG, Config.DEFAULT_TARGET);
        boolean forceHome = s.getBool(Config.KEY_FORCE_HOME, true);
        Dbg.i("SYSTEM", "target=" + target + " forceHome=" + forceHome);
        if (forceHome) {
            HomeRedirectHook.install(this, param.getClassLoader(), target, ctx());
        }
    }

    @Override
    public void onPackageReady(XposedModuleInterface.PackageReadyParam param) {
        Settings s = new Settings(this);
        String target = s.getString(Config.KEY_TARGET_PKG, Config.DEFAULT_TARGET);
        String pkg = param.getPackageName();
        Context ctx = ctx();
        Dbg.i("LIFECYCLE", "pkg ready " + pkg + " (target=" + target + ")");
        if (!pkg.equals(target)) return;
        if (s.getBool(Config.KEY_WALLPAPER_BRIDGE, false)) {
            ThemeBridgeHook.install(this, param.getClassLoader(), ctx, target);
        }
        // 第三方桌面启动时顺便确认默认桌面
        HomeRedirectHook.setDefaultHome(target, ctx);
    }

    @Override
    public void onPackageLoaded(XposedModuleInterface.PackageLoadedParam param) {
        Settings s = new Settings(this);
        if (!s.getBool(Config.KEY_DISABLE_FLYME, false)) return;
        // 只在应用进程里尝试一次，失败会自己降级
        Dbg.once("disable", "FREEZE", "disable flyme requested");
    }

    private static Context ctx() {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object t = at.getMethod("currentActivityThread").invoke(null);
            Object app = at.getMethod("getApplication").invoke(t);
            if (app instanceof Application) return (Context) app;
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** 简易设置读取（与模块 App 共用 prefs 名） */
    static final class Settings {
        private final android.content.SharedPreferences sp;

        Settings(XposedInterface x) {
            android.content.SharedPreferences p = null;
            try {
                p = x.getRemotePreferences(Config.PREFS);
            } catch (Throwable t) {
                Dbg.w("SETTINGS", "remote prefs unavailable: " + t);
            }
            sp = p;
        }

        String getString(String k, String def) {
            if (sp == null) return def;
            try {
                String v = sp.getString(k, def);
                return v == null ? def : v;
            } catch (Throwable t) {
                return def;
            }
        }

        boolean getBool(String k, boolean def) {
            if (sp == null) return def;
            try {
                return sp.getBoolean(k, def);
            } catch (Throwable t) {
                return def;
            }
        }
    }
}