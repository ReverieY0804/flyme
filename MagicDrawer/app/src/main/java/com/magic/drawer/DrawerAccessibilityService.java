package com.magic.drawer;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.os.Build;
import android.view.accessibility.AccessibilityEvent;

/**
 * 无障碍服务 —— 监听桌面按键，实现「从桌面直接拉起抽屉」。
 *
 * 支持几种触发方式（在设置里可切换）：
 *   · 在桌面按下「返回」键
 *   · 在桌面按下「最近任务」键
 *   · 在桌面连续快速返回两次
 *
 * 注意：无障碍服务无法读取「上滑」这类手势，只能拿到按键与窗口变化事件。
 */
public class DrawerAccessibilityService extends AccessibilityService {

    /** 桌面应用的包名 */
    private static final String[] LAUNCHER_PKGS = {
            "com.miui.home",
            "com.android.launcher3",
            "ch.deletescape.lawnchair"
    };

    private long lastBackTime;

    @Override
    public void onServiceConnected() {
        super.onServiceConnected();
        getSharedPreferences(DrawerConfig.PREFS, MODE_PRIVATE).edit()
                .putBoolean("a11y_connected", true).apply();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        if (event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        // 仅在窗口变化时记录当前前台包，用于判断「在桌面上」触发
        try {
            if (event.getPackageName() != null) {
                currentPkg = event.getPackageName().toString();
            }
        } catch (Throwable ignored) {
        }
    }

    private String currentPkg = "";

    /** 判断当前是否在桌面 */
    private boolean onLauncher() {
        for (String p : LAUNCHER_PKGS) {
            if (p.equals(currentPkg)) return true;
        }
        return false;
    }

    /**
     * 按键事件：无障碍服务可以拦截系统按键（需在配置里声明 canRequestFilterKeyEvents）。
     * 这里只处理返回键的「双击」和「长按最近任务」。
     */
    @Override
    protected boolean onKeyEvent(android.view.KeyEvent event) {
        if (event == null) return false;
        if (!onLauncher()) return false;

        boolean enabled = getSharedPreferences(DrawerConfig.PREFS, MODE_PRIVATE)
                .getBoolean("a11y_trigger", true);
        if (!enabled) return false;

        int code = event.getKeyCode();
        int action = event.getAction();

        // 返回键双击
        if (code == android.view.KeyEvent.KEYCODE_BACK) {
            if (action == android.view.KeyEvent.ACTION_DOWN) {
                long now = System.currentTimeMillis();
                if (now - lastBackTime < 400) {
                    lastBackTime = 0;
                    launchDrawer();
                    return true; // 消费掉这次返回键
                }
                lastBackTime = now;
            }
            return false;
        }

        // 最近任务键（KEYCODE_APP_SWITCH）
        if (code == android.view.KeyEvent.KEYCODE_APP_SWITCH
                && action == android.view.KeyEvent.ACTION_DOWN) {
            launchDrawer();
            return true;
        }

        return false;
    }

    private void launchDrawer() {
        try {
            Intent i = new Intent(this, DrawerActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                            | Intent.FLAG_ACTIVITY_SINGLE_TOP
                            | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            startActivity(i);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        getSharedPreferences(DrawerConfig.PREFS, MODE_PRIVATE).edit()
                .putBoolean("a11y_connected", false).apply();
    }
}