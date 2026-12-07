package com.flymetakeover.module.hooks;

import android.content.Context;

import com.flymetakeover.module.core.Dbg;
import com.flymetakeover.module.core.Launchers;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;

/**
 * 冻结 Flyme 桌面：调用 PackageManager.setApplicationEnabledSetting 把 Flyme 桌面 disable。
 *
 * 注意：disable 之后若没切好默认桌面，按 Home 会没反应（系统会弹选择器）。
 * 所以这里先 set-home-activity，再 disable。
 */
public final class DisableFlymeHook {

    private DisableFlymeHook() {
    }

    public static void apply(XposedInterface xposed, ClassLoader cl, String flymePkg, String targetPkg,
                             Context ctx, boolean disable) {
        if (flymePkg == null || flymePkg.equals(targetPkg)) {
            Dbg.w("FREEZE", "flyme launcher unknown or equals target, skip");
            return;
        }
        if (disable) {
            HomeRedirectHook.setDefaultHome(targetPkg, ctx);
        }
        // Android 9+ 的隐藏 API：PackageManager.setApplicationEnabledSetting 需要 INSTALL_PACKAGES/root
        String cmd = disable
                ? "pm disable-user --user 0 " + flymePkg
                : "pm enable " + flymePkg;
        boolean ok = Launchers.su(cmd);
        Dbg.i("FREEZE", cmd + " -> " + ok);
        if (!ok) {
            Dbg.w("FREEZE", "需要 root（SukiSU / KernelSU / Magisk）才能冻结 Flyme 桌面");
        }
    }

    /** 用 hidden API 反射的方式（有 INSTALL_PACKAGES 的 system 进程可用） */
    public static boolean viaReflect(Class<?> pmCls, Object pm, String pkg, int state) {
        try {
            Method m = pmCls.getMethod("setApplicationEnabledSetting", String.class, int.class, int.class);
            m.invoke(pm, pkg, state, 0 /* DONT_KILL_APP */);
            return true;
        } catch (Throwable t) {
            Dbg.w("FREEZE", "reflect enable-setting failed: " + t);
            return false;
        }
    }
}