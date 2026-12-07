package com.flymetakeover.module.core;

/** 常量与设置键（模块 ②：第三方桌面接管 Flyme 桌面） */
public final class Config {

    public static final String PREFS = "flymetakeover";

    /** 要接管的第三方桌面包名（小米桌面 / Nova / Lawnchair 等） */
    public static final String KEY_TARGET_PKG = "target_launcher_pkg";
    public static final String DEFAULT_TARGET = "com.miui.home";

    /** 是否拦截 Home 键 / 消息键，强制回到第三方桌面 */
    public static final String KEY_FORCE_HOME = "force_home";

    /** 是否冻结/禁用 Flyme 桌面（用 pm disable-user，需要 root 或 Shizuku） */
    public static final String KEY_DISABLE_FLYME = "disable_flyme_desktop";

    /** 是否给第三方桌面提供 Flyme 图标包的数据来源 */
    public static final String KEY_FLYME_ICONS = "flyme_icons";

    /** 是否把 Flyme 的壁纸目录暴露给第三方桌面 */
    public static final String KEY_WALLPAPER_BRIDGE = "wallpaper_bridge";

    /** 探针 */
    public static final String KEY_TRACE = "trace_enabled";

    private Config() {
    }
}