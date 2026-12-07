package com.flymedesk.module.core;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

import io.github.libxposed.api.XposedInterface;

/**
 * 设置读取封装：优先用 LSPosed 的 RemotePreferences（宿主进程里实时读到 App 的改动），
 * 读不到时退回本地 SharedPreferences，保证模块任何时候都不会因为读设置崩掉。
 */
public final class Settings {

    private final Map<String, Object> cache = new HashMap<String, Object>();
    private SharedPreferences sp;

    public Settings(XposedInterface xposed, String prefsName) {
        if (xposed != null) {
            try {
                sp = xposed.getRemotePreferences(prefsName);
            } catch (Throwable t) {
                Dbg.w("SETTINGS", "remote prefs unavailable: " + t);
            }
        }
        if (sp == null) {
            try {
                Context ctx = currentApplication();
                if (ctx != null) sp = ctx.getSharedPreferences(prefsName, Context.MODE_PRIVATE);
            } catch (Throwable ignored) {
            }
        }
        Dbg.i("SETTINGS", "prefs = " + (sp == null ? "null" : "ok"));
    }

    private static Context currentApplication() {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object thread = at.getMethod("currentActivityThread").invoke(null);
            Object app = at.getMethod("getApplication").invoke(thread);
            return app instanceof Context ? (Context) app : null;
        } catch (Throwable t) {
            return null;
        }
    }

    public int getInt(String key, int def) {
        if (sp == null) return def;
        try {
            return sp.getInt(key, def);
        } catch (Throwable t) {
            try {
                return Integer.parseInt(String.valueOf(sp.getString(key, String.valueOf(def))));
            } catch (Throwable ignore) {
                return def;
            }
        }
    }

    public boolean getBool(String key, boolean def) {
        if (sp == null) return def;
        try {
            return sp.getBoolean(key, def);
        } catch (Throwable t) {
            return def;
        }
    }

    public String getString(String key, String def) {
        if (sp == null) return def;
        try {
            String v = sp.getString(key, def);
            return v == null ? def : v;
        } catch (Throwable t) {
            return def;
        }
    }

    // ---------------------------------------------------------------- typed helpers


    public int gridCols() {
        int c = getInt(Config.KEY_GRID_COLS, 0);
        return (c == 4 || c == 5 || c == 6) ? c : 0;
    }

    public int iconSizeDp() {
        int v = getInt(Config.KEY_ICON_SIZE_DP, 0);
        return v > 16 && v < 200 ? v : 0;
    }

    public Boolean showLabel() {
        String raw = getString(Config.KEY_SHOW_LABEL, "auto");
        if ("true".equalsIgnoreCase(raw)) return Boolean.TRUE;
        if ("false".equalsIgnoreCase(raw)) return Boolean.FALSE;
        return null;
    }

    public int windowHeightPct() {
        int v = getInt(Config.KEY_WINDOW_HEIGHT_PCT, 0);
        return v >= 30 && v <= 100 ? v : 0;
    }

    public int blurRadius() {
        int v = getInt(Config.KEY_BLUR_RADIUS, 0);
        return v > 0 ? v : 0;
    }

    public String labelColor() {
        return getString(Config.KEY_LABEL_COLOR, Config.DEFAULTS_LABEL_COLOR);
    }

    public int gridTopPad() {
        int v = getInt(Config.KEY_GRID_TOP_PAD, 0);
        return v >= 0 && v <= 400 ? v : 0;
    }

    public String[] quickPay() {
        String raw = getString(Config.KEY_QUICK_PAY, Config.DEFAULTS_QUICK_PAY);
        if (raw == null || raw.trim().isEmpty()) return new String[0];
        return raw.split("\\s*,\\s*");
    }

    public String launcherPkg() {
        return getString(Config.KEY_LAUNCHER_PKG, "");
    }

    /** 自定义背景图：拷贝到模块私有目录后的绝对路径，空 = 不用自定义背景 */
    public String backgroundImage() {
        String p = getString(Config.KEY_BG_IMAGE, "");
        if (p == null || p.trim().isEmpty()) return null;
        try {
            java.io.File f = new java.io.File(p.trim());
            return f.isFile() && f.canRead() ? f.getAbsolutePath() : null;
        } catch (Throwable t) {
            return null;
        }
    }
}
