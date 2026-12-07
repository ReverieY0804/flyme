package com.flymetakeover.module.core;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import java.util.ArrayList;
import java.util.List;

/** 桌面 / 包管理相关的公共逻辑 */
public final class Launchers {

    private Launchers() {
    }

    /** 当前系统认定的默认桌面 */
    public static String currentHome(Context ctx) {
        try {
            Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            ResolveInfo ri = ctx.getPackageManager().resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
            return ri == null || ri.activityInfo == null ? null : ri.activityInfo.packageName;
        } catch (Throwable t) {
            return null;
        }
    }

    /** 所有已安装的桌面 */
    public static List<String> allHomes(Context ctx) {
        List<String> out = new ArrayList<String>();
        try {
            Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            for (ResolveInfo ri : ctx.getPackageManager().queryIntentActivities(home, 0)) {
                if (ri.activityInfo != null && !out.contains(ri.activityInfo.packageName)) {
                    out.add(ri.activityInfo.packageName);
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    public static boolean installed(Context ctx, String pkg) {
        if (ctx == null || pkg == null) return false;
        try {
            ctx.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 第三方桌面的启动 Activity */
    public static String homeActivity(Context ctx, String pkg) {
        try {
            Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .setPackage(pkg);
            ResolveInfo ri = ctx.getPackageManager().resolveActivity(home, 0);
            if (ri != null && ri.activityInfo != null) return ri.activityInfo.name;
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** 用 root（su）执行 pm 命令；失败返回 false */
    public static boolean su(String cmd) {
        Process p = null;
        try {
            p = Runtime.getRuntime().exec(new String[]{"su", "-c", cmd});
            return p.waitFor() == 0;
        } catch (Throwable t) {
            Dbg.w("SU", "exec failed: " + t);
            return false;
        } finally {
            if (p != null) p.destroy();
        }
    }
}