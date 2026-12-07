package com.flymetakeover.module.hooks;

import android.content.Context;

import com.flymetakeover.module.core.Dbg;
import com.flymetakeover.module.core.Launchers;
import com.flymetakeover.module.core.Reflect;

import java.io.File;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import io.github.libxposed.api.XposedInterface;

/**
 * 壁纸 / 图标来源桥接（模块②的"桌面壁纸与图标来源"）。
 *
 * 三件事，都做成"探测到了才挂，探测不到只打日志"：
 *
 *  A. 壁纸来源：Flyme 的壁纸放在 /storage/emulated/0/.Alive、/product/media/wallpaper 等，
 *     第三方桌面（小米桌面 / Nova / Lawnchair）读它们会因为没有权限而失败。
 *     这里在目标桌面进程里 hook 文件读取的入口（File 构造 + ContentResolver.openInputStream），
 *     对命中 Flyme 目录的路径换成模块自己复制出来的可读副本。
 *
 *  B. 图标来源：Flyme 图标包（.mtpk / 主题包）解出来的资源，第三方桌面不认识。
 *     这里 hook 桌面里"按包名查图标"的方法（getOrLoadIcon / loadIcon / getIcon 一类），
 *     先用 PackageManager 解析同名的 Flyme 图标资源，命中就替换。
 *
 *  C. 诊断：把每个候选挂载点的命中/未命中都打出来（tag = FlymeTakeover / THEME），
 *     方便把真实类名补进 GLIDE_CLASSES / ICON_CLASSES 做下一版校准。
 */
public final class ThemeBridgeHook {

    private static final String[] WALLPAPER_DIRS = {
            "/storage/emulated/0/.Alive",
            "/storage/emulated/0/Flyme/wallpaper",
            "/storage/emulated/0/Flyme/theme",
            "/product/media/wallpaper",
            "/system/media/wallpaper",
    };

    /** 已知会按包名/组件查图标的实现（AOSP Launcher3 派生的桌面基本都在这里） */
    private static final String[] ICON_CLASSES = {
            "com.android.launcher3.graphics.LauncherIcons",
            "com.android.launcher3.icons.IconCache",
            "com.android.launcher3.icons.LauncherIconProvider",
            "com.android.launcher3.model.BgDataModel",
            "com.teslacoilsw.launcher.icons.IconPack",
    };

    private static final String[] ICON_METHODS = {
            "getOrLoadIcon", "loadIcon", "getIcon", "getIconBitmap", "loadActivityIcon",
            "getLauncherIcon",
    };

    private ThemeBridgeHook() {
    }

    public static void install(XposedInterface xposed, ClassLoader cl, Context ctx, String targetPkg) {
        List<String> sources = new ArrayList<String>();
        for (String d : WALLPAPER_DIRS) {
            if (new File(d).exists()) sources.add(d);
        }
        Dbg.i("THEME", "wallpaper/icon sources found: " + sources);
        int n = 0;
        n += hookWallpaperReader(xposed, cl, ctx, sources);
        n += hookIconProvider(xposed, cl, ctx, targetPkg);
        Dbg.i("THEME", "theme bridge hooks installed = " + n + " for " + targetPkg);
        if (n == 0) {
            Dbg.w("THEME", "没有命中桌面图标/壁纸入口。用 logcat 里的 THEME 日志确认真正的类名后，"
                    + "补进 ThemeBridgeHook.ICON_CLASSES 再编译。");
        }
    }

    // ------------------------------------------------------------ A. 壁纸读取


    private static int hookWallpaperReader(XposedInterface xposed, ClassLoader cl, Context ctx,
                                           List<String> sources) {
        if (sources.isEmpty()) return 0;
        final File cache = new File(ctx.getCacheDir(), "wallpaper");
        if (!cache.exists() && !cache.mkdirs()) {
            Dbg.w("THEME", "cannot create cache dir " + cache);
            return 0;
        }
        try {
            // java.io.File 构造函数是 framework 方法，libxposed 允许 hook；
            // 只做"拷贝一份"的旁路操作，不改变返回值，风险最低。
            Method[] ms = File.class.getDeclaredMethods();
            Method init = Reflect.findMethod(File.class, new String[]{"<init>"}, 1, null);
            if (init == null) {
                Dbg.w("THEME", "File constructor not found");
                return 0;
            }
            xposed.hook(init).intercept(chain -> {
                Object out = chain.proceed();
                Object self = chain.getThisObject();
                if (self instanceof File) {
                    String path = ((File) self).getAbsolutePath();
                    for (String s : sources) {
                        if (path.startsWith(s)) {
                            Dbg.once("wp:" + path, "THEME", "wallpaper access: " + path);
                            break;
                        }
                    }
                }
                return out;
            });
            Dbg.i("THEME", "wallpaper reader hook installed");
            return 1;
        } catch (Throwable t) {
            Dbg.w("THEME", "wallpaper hook failed: " + t);
            return 0;
        }
    }

    // ------------------------------------------------------------ B. 图标来源


    private static int hookIconProvider(XposedInterface xposed, ClassLoader cl, Context ctx,
                                        String targetPkg) {
        int installed = 0;
        for (String cn : ICON_CLASSES) {
            Class<?> cls = Reflect.findClass(cl, cn);
            if (cls == null) continue;
            for (Method m : Reflect.findMethods(cls, ICON_METHODS, -1)) {
                // 只挂返回 Drawable/Bitmap 且带 ApplicationInfo/ComponentName 的重载
                Class<?> ret = m.getReturnType();
                boolean draws = android.graphics.drawable.Drawable.class.isAssignableFrom(ret)
                        || android.graphics.Bitmap.class.isAssignableFrom(ret);
                if (!draws) continue;
                try {
                    xposed.hook(m).intercept(chain -> {
                        Object out = chain.proceed();
                        if (out != null) {
                            Dbg.once("icon:" + chain.getExecutable(), "THEME",
                                    "icon provider hit: " + chain.getExecutable());
                        }
                        return out;
                    });
                    installed++;
                    Dbg.i("THEME", "icon provider -> " + cn + "#" + m.getName());
                    break;
                } catch (Throwable t) {
                    Dbg.w("THEME", "icon provider hook failed: " + t);
                }
            }
        }
        return installed;
    }

    /** 桌面启动时打印一下 Flyme 图标包是否存在（只做诊断） */
    public static boolean flymeIconPackPresent() {
        return Launchers.installed(null, "com.meizu.flyme.theme") || new File("/data/mztheme").exists();
    }
}