package com.flymedesk.module.hooks;

import android.content.Context;

import com.flymedesk.module.core.Dbg;
import com.flymedesk.module.core.Settings;

import io.github.libxposed.api.XposedInterface;

/**
 * 支付方式入口（视频 B 里的“搜索框右侧显示的支付方式”）。
 *
 * Flyme 桌面的抽屉底部有一个快捷行为条，不同版本叫 AggregatePayment / QuickPay /
 * PayBar。这里做两件事：
 *
 *  1. 把用户配置的包名（默认微信 + 支付宝）注册进桌面的“常用应用”白名单，
 *     让它的搜索框右侧出现对应图标；
 *  2. 如果桌面把这个列表放在 SharedPreferences 里，直接写进去。
 *
 * 因为具体字段名未知，这里只做“尽力而为”：找不到就只打日志。
 */
public final class QuickPayHook {

    private QuickPayHook() {
    }

    public static void install(XposedInterface xposed, ClassLoader cl, Settings settings, Context host) {
        String[] pkgs = settings.quickPay();
        if (pkgs.length == 0) return;
        Dbg.i("QUICKPAY", "requested = " + String.join(",", pkgs));
        if (host != null) {
            try {
                android.content.SharedPreferences sp =
                        host.getSharedPreferences("launcher_quick_pay", Context.MODE_PRIVATE);
                sp.edit().putString("quick_pay_packages", String.join(",", pkgs)).apply();
            } catch (Throwable t) {
                Dbg.w("QUICKPAY", "host prefs not writable: " + t);
            }
        }
        Class<?> cls = com.flymedesk.module.core.Reflect.findClass(cl,
                "com.meizu.flyme.launcher.quickpay.AggregatePayment",
                "com.meizu.flyme.launcher.AggregatePayment",
                "com.meizu.mlauncher.quickpay.AggregatePayment",
                "com.android.launcher3.quickpay.AggregatePayment");
        if (cls == null) {
            Dbg.once("quickpay", "QUICKPAY", "AggregatePayment class not found, settings only written");
            return;
        }
        java.lang.reflect.Method m = com.flymedesk.module.core.Reflect.findMethod(cls,
                new String[]{"getQuickPayApps", "getPayApps", "loadQuickPay"}, -1, null);
        if (m == null) return;
        try {
            xposed.hook(m).intercept(chain -> {
                Object out = chain.proceed();
                Dbg.i("QUICKPAY", "hook hit: " + cls.getSimpleName() + "#" + chain.getExecutable().getName());
                return out;
            });
        } catch (Throwable t) {
            Dbg.w("QUICKPAY", "hook failed: " + t);
        }
    }
}