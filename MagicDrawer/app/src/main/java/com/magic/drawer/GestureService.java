package com.magic.drawer;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.IBinder;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;

/**
 * 手势唤起服务 —— 支持多种手势，用户可在设置里自由组合。
 *
 * 支持的手势：
 *   · 双指外拉（屏幕左右边缘）
 *   · 三指上滑
 *   · 三指下滑
 *   · 双指上滑
 *   · 双击屏幕边缘
 *   · 长按屏幕边缘
 *
 * 实现：在屏幕四周铺设透明触摸区，把触摸事件转发给手势判定器。
 */
public class GestureService extends Service {

    private WindowManager wm;
    private final java.util.List<View> zones = new java.util.ArrayList<View>();

    // ---- 手势判定状态 ----
    private int mode = 0;              // 0=无 1=双指外拉 2=多指纵向 3=双击 4=长按
    private float sumBaseX, sumBaseY;
    private int pointerCount;
    private long downTime;
    private float downRawX, downRawY;
    private long lastTapTime;
    private boolean multiFired;

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(2, buildNotification());
        if (wm == null) wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        if (zones.isEmpty()) addZones();
        return START_STICKY;
    }

    private String enabledList() {
        return getSharedPreferences(DrawerConfig.PREFS, MODE_PRIVATE)
                .getString("gestures", "three_up");
    }

    private boolean on(String key) {
        String list = enabledList();
        return list != null && list.contains(key);
    }

    private Notification buildNotification() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel("magic_gesture",
                    "魔法抽屉 · 手势", NotificationManager.IMPORTANCE_MIN);
            ch.setShowBadge(false);
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(ch);
        }
        PendingIntent pi = PendingIntent.getActivity(this, 0,
                new Intent(this, DrawerActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, "magic_gesture")
                : new Notification.Builder(this);
        return b.setContentTitle("魔法抽屉 · 手势已开启")
                .setContentText("手势唤起已就绪")
                .setSmallIcon(android.R.drawable.ic_menu_sort_by_size)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
    }

    /** 四周铺透明触摸区 */
    private void addZones() {
        int type = Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;

        int w = getResources().getDisplayMetrics().widthPixels;
        int h = getResources().getDisplayMetrics().heightPixels;
        int edge = (int) dp(70);     // 边缘触摸区宽度
        int bottom = (int) dp(90);   // 底部触摸区高度

        // 左边缘
        addZone(type, flags, edge, h, Gravity.TOP | Gravity.START, 0, 0, "left");
        // 右边缘
        addZone(type, flags, edge, h, Gravity.TOP | Gravity.END, 0, 0, "right");
        // 底部
        addZone(type, flags, w, bottom, Gravity.BOTTOM, 0, 0, "bottom");
    }

    private void addZone(int type, int flags, int w, int h, int gravity, int x, int y, String name) {
        WindowManager.LayoutParams lp =
                new WindowManager.LayoutParams(w, h, type, flags, PixelFormat.TRANSLUCENT);
        lp.gravity = gravity;
        lp.x = x;
        lp.y = y;

        FrameLayout v = new FrameLayout(this);
        v.setBackgroundColor(Color.TRANSPARENT);
        v.setTag(name);
        v.setOnTouchListener((view, e) -> onTouch(e));
        try {
            wm.addView(v, lp);
            zones.add(v);
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------ 手势判定

    private boolean onTouch(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                multiFired = false;
                pointerCount = 1;
                downTime = System.currentTimeMillis();
                downRawX = e.getRawX();
                downRawY = e.getRawY();
                sumBaseX = e.getRawX();
                sumBaseY = e.getRawY();
                mode = 0;
                return true;

            case MotionEvent.ACTION_POINTER_DOWN:
                pointerCount = e.getPointerCount();
                sumBaseX = sumRawX(e);
                sumBaseY = sumRawY(e);
                break;

            case MotionEvent.ACTION_MOVE: {
                int pc = e.getPointerCount();
                float dx = sumRawX(e) - sumBaseX;
                float dy = sumRawY(e) - sumBaseY;

                // 三指上滑 / 双指上滑
                if (pc >= 2 && dy < -dp(70) && !multiFired) {
                    boolean three = pc >= 3;
                    if ((three && on("three_up")) || (!three && on("two_up"))) {
                        multiFired = true;
                        openDrawer();
                        return true;
                    }
                }
                // 三指下滑
                if (on("three_down") && pc >= 3 && dy > dp(70) && !multiFired) {
                    multiFired = true;
                    openDrawer();
                    return true;
                }
                return true;
            }

            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_UP: {
                long held = System.currentTimeMillis() - downTime;
                float moved = Math.abs(e.getRawX() - downRawX) + Math.abs(e.getRawY() - downRawY);

                // 长按边缘
                if (on("long_press") && held > 600 && moved < dp(20)) {
                    openDrawer();
                    return true;
                }
                // 双击边缘
                if (on("double_tap") && held < 300 && moved < dp(20)) {
                    long now = System.currentTimeMillis();
                    if (now - lastTapTime < 350) {
                        lastTapTime = 0;
                        openDrawer();
                    } else {
                        lastTapTime = now;
                    }
                }
                return true;
            }

            case MotionEvent.ACTION_CANCEL:
                return true;
        }
        return false;
    }

    private float sumRawX(MotionEvent e) {
        float s = 0;
        for (int i = 0; i < e.getPointerCount(); i++) {
            try {
                s += e.getRawX(i);
            } catch (Throwable t) {
                s += e.getRawX();
            }
        }
        return s / Math.max(1, e.getPointerCount());
    }

    private float sumRawY(MotionEvent e) {
        float s = 0;
        for (int i = 0; i < e.getPointerCount(); i++) {
            try {
                s += e.getRawY(i);
            } catch (Throwable t) {
                s += e.getRawY();
            }
        }
        return s / Math.max(1, e.getPointerCount());
    }

    private void openDrawer() {
        try {
            startActivity(new Intent(this, DrawerActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                            | Intent.FLAG_ACTIVITY_SINGLE_TOP
                            | Intent.FLAG_ACTIVITY_NO_ANIMATION));
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        for (View v : zones) {
            try {
                wm.removeView(v);
            } catch (Throwable ignored) {
            }
        }
        zones.clear();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}