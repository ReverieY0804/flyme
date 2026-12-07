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
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.IBinder;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;

/**
 * 悬浮球 —— 支持：
 *   · 单击打开抽屉
 *   · 拖动移动位置
 *   · 松手自动吸附到屏幕边缘
 *   · 长按回到主页
 */
public class FloatingService extends Service {

    private WindowManager wm;
    private View ball;
    private WindowManager.LayoutParams lp;
    private int startX, startY;
    private float downX, downY;
    private boolean moved;
    private long downTime;

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(1, buildNotification());
        if (ball == null) showBall();
        return START_STICKY;
    }

    private Notification buildNotification() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel("magic",
                    "魔法抽屉", NotificationManager.IMPORTANCE_MIN);
            ch.setShowBadge(false);
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(ch);
        }
        PendingIntent pi = PendingIntent.getActivity(this, 0,
                new Intent(this, DrawerActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, "magic")
                : new Notification.Builder(this);
        return b.setContentTitle("魔法抽屉")
                .setContentText("点悬浮球唤起抽屉，长按打开设置")
                .setSmallIcon(android.R.drawable.ic_menu_sort_by_size)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
    }

    private void showBall() {
        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);

        float d = getResources().getDisplayMetrics().density;
        int size = (int) (52 * d);

        FrameLayout container = new FrameLayout(this);

        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_fg);
        icon.setColorFilter(Color.WHITE);
        int ip = (int) (15 * d);
        icon.setPadding(ip, ip, ip, ip);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(size, size);
        container.addView(icon, ilp);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF03B6EF5);
        bg.setShape(GradientDrawable.OVAL);
        container.setBackground(bg);
        container.setElevation(12 * d);

        int type = Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        lp = new WindowManager.LayoutParams(size, size, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = getResources().getDisplayMetrics().widthPixels - size - (int) (12 * d);
        lp.y = (int) (getResources().getDisplayMetrics().heightPixels * 0.62f);

        container.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getRawX();
                    downY = e.getRawY();
                    startX = lp.x;
                    startY = lp.y;
                    moved = false;
                    downTime = System.currentTimeMillis();
                    v.animate().scaleX(0.88f).scaleY(0.88f).setDuration(90).start();
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    int dx = (int) (e.getRawX() - downX);
                    int dy = (int) (e.getRawY() - downY);
                    if (Math.abs(dx) > 10 || Math.abs(dy) > 10) moved = true;
                    if (moved) {
                        lp.x = startX + dx;
                        lp.y = startY + dy;
                        try {
                            wm.updateViewLayout(ball, lp);
                        } catch (Throwable ignored) {
                        }
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    v.animate().scaleX(1f).scaleY(1f).setDuration(90).start();
                    if (!moved) {
                        long held = System.currentTimeMillis() - downTime;
                        // 不论长短按，都只打开抽屉 —— 不进设置页
                        startActivity(new Intent(FloatingService.this, DrawerActivity.class)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                                        | Intent.FLAG_ACTIVITY_NO_ANIMATION));
                    } else {
                        snapToEdge();
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    v.animate().scaleX(1f).scaleY(1f).setDuration(90).start();
                    return true;
            }
            return false;
        });

        ball = container;
        try {
            wm.addView(ball, lp);
        } catch (Throwable t) {
            stopSelf();
        }
    }

    /** 松手吸附到最近边缘 */
    private void snapToEdge() {
        int w = getResources().getDisplayMetrics().widthPixels;
        int size = ball.getWidth();
        int target = lp.x + size / 2 < w / 2 ? 0 : w - size;
        ball.animate()
                .x(target)
                .setDuration(180)
                .start();
        lp.x = target;
        try {
            wm.updateViewLayout(ball, lp);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (ball != null && wm != null) {
            try {
                wm.removeView(ball);
            } catch (Throwable ignored) {
            }
            ball = null;
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}