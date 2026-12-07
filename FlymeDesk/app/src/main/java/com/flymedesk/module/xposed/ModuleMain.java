package com.flymedesk.module.xposed;

import android.app.Application;
import android.content.Context;

import com.flymedesk.module.core.Config;
import com.flymedesk.module.core.Dbg;
import com.flymedesk.module.core.LauncherDiscovery;
import com.flymedesk.module.core.Settings;
import com.flymedesk.module.hooks.DrawerHook;
import com.flymedesk.module.hooks.QuickPayHook;
import com.flymedesk.module.hooks.TraceHook;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

/**
 * libxposed API 102 入口。LSPosed 会在作用域内的目标进程里实例化本类并回调下面的方法。
 *
 * 生命周期：
 *   onModuleLoaded  -> 记录进程名（判断是不是桌面进程）
 *   onPackageReady  -> 拿到 ClassLoader 后安装所有 hook
 */
public class ModuleMain extends XposedModule {

    private Settings settings;

    @Override
    public void onModuleLoaded(XposedModuleInterface.ModuleLoadedParam param) {
        Dbg.i("LIFECYCLE", "loaded in process=" + param.getProcessName()
                + " systemServer=" + param.isSystemServer()
                + " flyme=" + Dbg.flymeVersion());
    }

    @Override
    public void onPackageReady(XposedModuleInterface.PackageReadyParam param) {
        String pkg = param.getPackageName();
        Context host = safeApplication();
        settings = new Settings(this, Config.PREFS);
        String target = LauncherDiscovery.detect(host, settings.launcherPkg());
        Dbg.i("LIFECYCLE", "package ready: " + pkg + " (launcher target = " + target + ")");
        if (target != null && !pkg.equals(target)) {
            Dbg.i("LIFECYCLE", "not the launcher process, skip hooks");
            return;
        }
        try {
            DrawerHook.install(this, param.getClassLoader(), settings, host);
            QuickPayHook.install(this, param.getClassLoader(), settings, host);
            TraceHook.install(this, param.getClassLoader(), settings, host);
        } catch (Throwable t) {
            Dbg.e("LIFECYCLE", "hook install failed", t);
        }
    }

    private static Context safeApplication() {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object thread = at.getMethod("currentActivityThread").invoke(null);
            Object app = at.getMethod("getApplication").invoke(thread);
            if (app instanceof Application) return (Context) app;
        } catch (Throwable ignored) {
        }
        return null;
    }
}