package com.flymedesk.module.core;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import java.util.List;

/**
 * 运行时找到“当前设备的 Flyme 桌面”：
 *
 *  1. 用户手动配置的包名
 *  2. 系统当前默认桌面（ACTION_MAIN + CATEGORY_HOME 的 preferred activity）
 *  3. 按候选包名探测
 *  4. 在已安装应用里按 name 含 launcher/desktop/flyme 兜底
 *
 * 结果缓存起来，并用 Dbg.i("DISCOVER", ...) 打印，便于真机校准。
 */
public final class LauncherDiscovery {

    private static String sPkg;

    private LauncherDiscovery() {
    }

    public static String detect(Context ctx, String configuredPkg) {
        if (configuredPkg != null && configuredPkg.trim().length() > 0) {
            String p = configuredPkg.trim();
            if (installed(ctx, p)) {
                sPkg = p;
                Dbg.i("DISCOVER", "using configured launcher: " + p);
                return p;
            }
            Dbg.w("DISCOVER", "configured launcher not installed: " + p);
        }
        if (sPkg != null && installed(ctx, sPkg)) return sPkg;

        // 当前默认桌面
        try {
            PackageManager pm = ctx.getPackageManager();
            Intent home = new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            ResolveInfo ri = pm.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
            if (ri != null && ri.activityInfo != null && !"android".equals(ri.activityInfo.packageName)) {
                sPkg = ri.activityInfo.packageName;
                Dbg.i("DISCOVER", "default home = " + sPkg + " / " + ri.activityInfo.name);
                return sPkg;
            }
        } catch (Throwable t) {
            Dbg.w("DISCOVER", "resolveActivity failed: " + t);
        }

        // 候选包名
        for (String p : Config.DEFAULT_CANDIDATES) {
            if (installed(ctx, p)) {
                sPkg = p;
                Dbg.i("DISCOVER", "candidate launcher: " + p);
                return p;
            }
        }

        // 模糊匹配
        try {
            PackageManager pm = ctx.getPackageManager();
            List<android.content.pm.PackageInfo> pkgs = pm.getInstalledPackages(0);
            for (android.content.pm.PackageInfo pi : pkgs) {
                String n = pi.packageName;
                if (!n.startsWith("com.")) continue;
                String low = n.toLowerCase();
                if (low.contains("launcher") || low.contains("desktop") || low.contains("flyme.launch")) {
                    if (low.contains("miui") || low.contains("nova") || low.contains("microsoft")) continue;
                    sPkg = n;
                    Dbg.i("DISCOVER", "fuzzy launcher: " + n);
                    return n;
                }
            }
        } catch (Throwable t) {
            Dbg.w("DISCOVER", "list packages failed: " + t);
        }
        Dbg.w("DISCOVER", "no Flyme launcher found; hooks stay idle");
        return null;
    }

    public static boolean installed(Context ctx, String pkg) {
        try {
            ctx.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 当前 enabled 的桌面（Home）应用名 */
    public static String currentHome(Context ctx) {
        try {
            Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            ResolveInfo ri = ctx.getPackageManager().resolveActivity(home, 0);
            return ri == null || ri.activityInfo == null ? null : ri.activityInfo.packageName;
        } catch (Throwable t) {
            return null;
        }
    }

    // ------------------------------------------------------------ module 2 支持


    /** 给桌面进程调用：把自身登记到静态变量，便于别的进程读取 */
    public static void registerSelf(Application app) {
        if (app == null) return;
        Context ctx = app.getBaseContext() != null ? app.getBaseContext() : app;
        sPkg = ctx.getPackageName();
        Dbg.i("DISCOVER", "module loaded in launcher process: " + sPkg);
    }

    public static String remembered() {
        return sPkg;
    }

    public static String describe(Object activity) {
        if (activity == null) return "null";
        if (!(activity instanceof Activity)) return String.valueOf(activity);
        Activity a = (Activity) activity;
        return a.getClass().getName() + "@" + Integer.toHexString(System.identityHashCode(a));
    }}
