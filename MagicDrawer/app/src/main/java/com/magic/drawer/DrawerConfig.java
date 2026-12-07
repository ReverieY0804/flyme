package com.magic.drawer;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 魔法抽屉的全部参数 —— 完全对应视频里的「抽屉设置」面板。
 * 现在由抽屉 App 自己实现，不再依赖任何桌面。
 */
public final class DrawerConfig {

    public static final String PREFS = "magic_drawer";

    /** 显示应用名称 */
    public boolean showAppNames = true;
    /** 图标大小 dp，视频里 60 */
    public int iconSizeDp = 60;
    /** 背景模糊值 0~100，视频里 69 */
    public int blurValue = 69;
    /** 窗口高度百分比 20~100，视频里 60 */
    public int windowHeight = 60;
    /** 文字颜色 0=自动 1=白 2=黑 */
    public int textColor = 1;
    /** 每行图标个数 4/5/6 */
    public int columns = 4;
    /** 自定义背景图路径 */
    public String background = "";
    /** 支付方式 wechat,alipay,unionpay */
    public String payMethods = "wechat,alipay";
    /** 玻璃拟态效果 */
    public boolean glassEffect = true;
    /** 窗口高度自动对齐整行（默认开） */
    public boolean autoHeight = true;

    private static final String K_NAMES = "show_names";
    private static final String K_ICON = "icon_dp";
    private static final String K_BLUR = "blur";
    private static final String K_HEIGHT = "height";
    private static final String K_COLOR = "text_color";
    private static final String K_COLS = "columns";
    private static final String K_BG = "background";
    private static final String K_PAY = "pay";
    private static final String K_GLASS = "glass";
    private static final String K_AUTOH = "auto_height";

    public static SharedPreferences sp(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static DrawerConfig load(Context ctx) {
        return loadFrom(sp(ctx));
    }

    public static DrawerConfig loadFrom(SharedPreferences p) {
        DrawerConfig c = new DrawerConfig();
        if (p == null) return c;
        c.showAppNames = bool(p, K_NAMES, true);
        c.iconSizeDp = (int) num(p, K_ICON, 60);
        c.blurValue = (int) num(p, K_BLUR, 69);
        c.windowHeight = (int) num(p, K_HEIGHT, 60);
        c.textColor = (int) num(p, K_COLOR, 1);
        c.columns = (int) num(p, K_COLS, 4);
        c.background = str(p, K_BG, "");
        c.payMethods = str(p, K_PAY, "wechat,alipay");
        c.glassEffect = bool(p, K_GLASS, true);
        c.autoHeight = bool(p, K_AUTOH, true);
        return c;
    }

    public void save(Context ctx) {
        SharedPreferences.Editor e = sp(ctx).edit();
        e.putString(K_NAMES, String.valueOf(showAppNames));
        e.putString(K_ICON, String.valueOf(iconSizeDp));
        e.putString(K_BLUR, String.valueOf(blurValue));
        e.putString(K_HEIGHT, String.valueOf(windowHeight));
        e.putString(K_COLOR, String.valueOf(textColor));
        e.putString(K_COLS, String.valueOf(columns));
        e.putString(K_BG, background == null ? "" : background);
        e.putString(K_PAY, payMethods);
        e.putString(K_GLASS, String.valueOf(glassEffect));
        e.putString(K_AUTOH, String.valueOf(autoHeight));
        e.commit();
    }

    public static boolean bool(SharedPreferences p, String k, boolean def) {
        try {
            Object o = p.getAll().get(k);
            if (o instanceof Boolean) return (Boolean) o;
            if (o instanceof String) return Boolean.parseBoolean(((String) o).trim());
            if (o instanceof Number) return ((Number) o).intValue() != 0;
        } catch (Throwable ignored) {
        }
        return def;
    }

    public static float num(SharedPreferences p, String k, float def) {
        try {
            Object o = p.getAll().get(k);
            if (o instanceof Number) return ((Number) o).floatValue();
            if (o instanceof String) {
                String s = ((String) o).trim();
                if (!s.isEmpty()) return Float.parseFloat(s);
            }
        } catch (Throwable ignored) {
        }
        return def;
    }

    public static String str(SharedPreferences p, String k, String def) {
        try {
            Object o = p.getAll().get(k);
            if (o != null) return String.valueOf(o);
        } catch (Throwable ignored) {
        }
        return def;
    }

    public int textColorValue(int auto) {
        switch (textColor) {
            case 1: return 0xFFFFFFFF;
            case 2: return 0xFF000000;
            default: return auto;
        }
    }

    public boolean hasPay(String m) {
        return payMethods != null && payMethods.contains(m);
    }

    @Override
    public String toString() {
        return "Drawer{names=" + showAppNames + " icon=" + iconSizeDp + "dp blur=" + blurValue
                + " h=" + windowHeight + "% color=" + textColor + " cols=" + columns
                + " bg=" + (background == null || background.isEmpty() ? "-" : "set")
                + " pay=" + payMethods + "}";
    }
}