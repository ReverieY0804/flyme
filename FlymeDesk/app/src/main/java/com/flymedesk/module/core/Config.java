package com.flymedesk.module.core;

import android.content.SharedPreferences;

/**
 * 用户设置（LSPosed 的 RemotePreferences，模块 App 写入，桌面进程读取）。
 *
 * 真实设备上首次使用无需改任何值，模块会自动发现 Flyme 桌面包；只有在自动发现失败时
 * 才需要打开 App，把日志里 TRACE 出来的包名/类名填进来。
 */
public final class Config {

    public static final String PREFS = "flymedesk";

    // ---------- 桌面发现 ----------
    /** 手动指定 Flyme 桌面包名；空 = 自动发现 */
    public static final String KEY_LAUNCHER_PKG = "launcher_pkg";
    /** 自动发现时优先尝试的包名（按顺序） */
    public static final String[] DEFAULT_CANDIDATES = {
            "com.meizu.flyme.launcher",
            "com.meizu.mlauncher",
            "com.meizu.desktop",
            "com.meizu.launcher3",
            "com.meizu.mzdesktop",
            "com.meizu.flyme.desktop",
    };

    // ---------- 抽屉 / 图标布局（视频 B 的设置项） ----------
    /** 每行图标个数：4 / 5 / 6 */
    public static final String KEY_GRID_COLS = "grid_cols";
    /** 图标大小（dp），0 = 不修改 */
    public static final String KEY_ICON_SIZE_DP = "icon_size_dp";
    /** 是否显示应用名 */
    public static final String KEY_SHOW_LABEL = "show_label";
    /** 抽屉窗口高度百分比，0 = 不修改 */
    public static final String KEY_WINDOW_HEIGHT_PCT = "window_height_pct";
    /** 背景模糊半径，0 = 不模糊 */
    public static final String KEY_BLUR_RADIUS = "blur_radius";
    /** 文字颜色：auto / white / black */
    public static final String KEY_LABEL_COLOR = "label_color";
    /** 抽屉里是否显示“工具”分组标题 */
    public static final String KEY_GROUP_HEADER = "group_header";
    /** 搜索框右侧显示的支付方式（按顺序，逗号分隔的包名） */
    public static final String KEY_QUICK_PAY = "quick_pay_pkgs";
    /** 自定义背景图路径（模块私有的图片拷贝） */
    public static final String KEY_BG_IMAGE = "bg_image";

    // ---------- 自上次编译后新增的实验项 ----------
    /** 抽屉网格顶部留白（dp） */
    public static final String KEY_GRID_TOP_PAD = "grid_top_pad";
    /** 是否禁用 Flyme 的 “智能建议 / 预加载应用” */
    public static final String KEY_DISABLE_PREDICT = "disable_predict";

    public static final String DEFAULTS_QUICK_PAY = "com.tencent.mm,com.eg.android.AlipayGphone";
    public static final String DEFAULTS_LABEL_COLOR = "auto";

    private Config() {
    }

    public static int getInt(SharedPreferences p, String key, int def) {
        try {
            return p.getInt(key, def);
        } catch (Throwable t) {
            try {
                return Integer.parseInt(p.getString(key, String.valueOf(def)));
            } catch (Throwable ignore) {
                return def;
            }
        }
    }

    public static boolean getBool(SharedPreferences p, String key, boolean def) {
        try {
            return p.getBoolean(key, def);
        } catch (Throwable t) {
            return def;
        }
    }

    public static String getString(SharedPreferences p, String key, String def) {
        try {
            return p.getString(key, def);
        } catch (Throwable t) {
            return def;
        }
    }
}