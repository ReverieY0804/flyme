package com.flymetakeover.module.hooks;

import android.content.Context;
import android.content.Intent;

import com.flymetakeover.module.core.Dbg;
import com.flymetakeover.module.core.Launchers;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;

/**
 * 在 system_server（或桌面所在的 framework 进程）里，把 Home 键 / 桌面意图指向第三方桌面。
 *
 * 挂载点：
 *   ActivityTaskManagerService.startActivity 系列（不同版本签名不同，按参数个数 + 名字搜）
 *   —— 只拦截 intent 里带 CATEGORY_HOME 且此时“默认桌面”还是 Flyme 的情况，
 *      把包名改成 target，再把 intent 继续下发。
 *
 * 为什么不用 `cmd package set-home-activity`：
 *   Flyme 桌面把自己声明成 persistent + 系统桌面，某些版本会抢回默认；
 *   hook 一层更稳，且随时可关。
 */
public final class HomeRedirectHook {

    private HomeRedirectHook() {
    }

    private static final String[][] TARGETS = {
            // 类名，方法名前缀
            {"com.android.server.wm.ActivityTaskManagerService", "startActivity"},
            {"com.android.server.wm.ActivityTaskManagerService", "startActivityAsUser"},
            {"com.android.server.am.ActivityManagerService", "startActivity"},
    };

    public static void install(XposedInterface xposed, ClassLoader cl, String targetPkg, Context ctx) {
        int installed = 0;
        for (String[] t : TARGETS) {
            Class<?> cls;
            try {
                cls = Class.forName(t[0], false, cl);
            } catch (Throwable e) {
                continue;
            }
            for (Method m : cls.getDeclaredMethods()) {
                if (!m.getName().startsWith(t[1])) continue;
                Class<?>[] ps = m.getParameterTypes();
                int intentIdx = -1;
                for (int i = 0; i < ps.length; i++) {
                    if (ps[i] == Intent.class) {
                        intentIdx = i;
                        break;
                    }
                }
                if (intentIdx < 0) continue;
                final int idx = intentIdx;
                try {
                    xposed.hook(m).intercept(chain -> {
                        java.util.List<Object> args = chain.getArgs();
                        Object a = args.get(idx);
                        if (a instanceof Intent) {
                            Intent in = (Intent) a;
                            if (in.hasCategory(Intent.CATEGORY_HOME)
                                    && in.getComponent() == null) {
                                Intent copy = new Intent(in);
                                copy.setPackage(targetPkg);
                                Object[] arr = args.toArray();
                                arr[idx] = copy;
                                Dbg.once("home", "HOME", "redirect home -> " + targetPkg);
                                return chain.proceed(arr);
                            }
                        }
                        return chain.proceed();
                    });
                    installed++;
                } catch (Throwable e) {
                    Dbg.w("HOOK", "home redirect: " + m + " failed: " + e);
                }
            }
        }
        Dbg.i("HOME", "redirect hooks installed = " + installed + " target=" + targetPkg);
    }

    /** 主动把默认桌面切成 target（root 可用时） */
    public static boolean setDefaultHome(String targetPkg, Context ctx) {
        String activity = Launchers.homeActivity(ctx, targetPkg);
        if (activity == null) {
            Dbg.w("HOME", "no home activity for " + targetPkg);
            return false;
        }
        boolean ok = Launchers.su("cmd package set-home-activity " + targetPkg + "/" + activity);
        Dbg.i("HOME", "set-home-activity " + targetPkg + "/" + activity + " ok=" + ok);
        return ok;
    }
}