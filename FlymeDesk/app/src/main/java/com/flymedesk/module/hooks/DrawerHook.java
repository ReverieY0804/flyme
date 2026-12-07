package com.flymedesk.module.hooks;

import android.app.Activity;
import android.content.Context;
import android.util.TypedValue;
import android.widget.TextView;

import com.flymedesk.module.core.Dbg;
import com.flymedesk.module.core.Reflect;
import com.flymedesk.module.core.Settings;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;

import io.github.libxposed.api.XposedInterface;

/**
 * 抽屉 / 图标布局定制（模块 ①）。
 *
 * 挂载思路（尽量不依赖具体类名）：
 *
 *  A. 抽屉窗口高度：hook 抽屉 View 的测量/布局（onMeasure / onLayout 里带 width,height 的），
 *     在 proceed 前把高度参数改小 —— 视觉上就是“窗口高度 60%”那种效果。
 *  B. 每行图标数：hook 网格的 setNumColumns(int) / setColumnCount(int) 一类方法。
 *  C. 图标大小：hook 桌面图标布局（DesktopLayout / CellLayout / WorkSpace）的
 *     onMeasure，改完尺寸后按设定重新调用 setPadding / 缩放。
 *  D. 应用名显示 / 颜色：hook TextView.setText 的调用点太贵；改为在
 *     setText 前判断 view 属于桌面图标（isIconLabel），命中再改可见性/颜色。
 *  E. 背景模糊：给抽屉根 View 设置 RenderEffect（Android 12+）。
 *
 * 由于 Flyme 12 的类名未知，本类先用“候选类名 + 反射搜索”绑定；未命中时只在日志里
 * 打一条 HOOK_SKIP，不影响桌面运行。
 */
public final class DrawerHook {

    /**
     * 候选类名。只用「确定安全」的名字：
     *  - AOSP Launcher3 的类名确定存在，很多第三方/魔改桌面都继承它
     *  - Flyme 自己的类名未验证前不硬编码，交给 TRACE 结果填进设置由用户覆盖
     */
    private static final String[] DRAWER_CLASSES = {
            "com.android.launcher3.allapps.AllAppsContainer",
            "com.android.launcher3.allapps.AllAppsRecyclerView",
            "com.android.launcher3.allapps.AllAppsPagedView",
            "com.android.launcher3.views.ScrimView",
    };

    private static final String[] GRID_CLASSES = {
            "com.android.launcher3.CellLayout",
            "com.android.launcher3.Workspace",
            "com.android.launcher3.allapps.AlphabeticalAppsList",
    };

    private static final String[] ICON_LABEL_CLASSES = {
            "com.android.launcher3.BubbleTextView",
            "com.android.launcher3.FolderIcon",
    };

    private static final AtomicBoolean BOUND = new AtomicBoolean(false);

    private final XposedInterface xposed;
    private final Settings settings;
    private final int cols;
    private final int iconDp;
    private final Boolean showLabel;

    private DrawerHook(XposedInterface xposed, Settings settings) {
        this.xposed = xposed;
        this.settings = settings;
        this.cols = settings.gridCols();
        this.iconDp = settings.iconSizeDp();
        this.showLabel = settings.showLabel();
    }

    public static void install(XposedInterface xposed, ClassLoader cl, Settings settings, Context host) {
        if (!BOUND.compareAndSet(false, true)) return;
        DrawerHook h = new DrawerHook(xposed, settings);
        int ok = 0;
        ok += h.hookGridColumns(cl);
        ok += h.hookDrawerWindow(cl);
        ok += h.hookIconSize(cl);
        ok += h.hookIconLabel(cl);
        ok += h.hookDrawerBlur(cl);
        Dbg.i("DRAWER", "hooks installed = " + ok + " (cols=" + h.cols + ", iconDp=" + h.iconDp +
                ", label=" + h.showLabel + ")");
        if (ok == 0) {
            Dbg.w("DRAWER", "没有命中任何已知类名。请打开 App 的 TRACE / 用 adb logcat 抓到真实类名后，"
                    + "写进 docs/flyme12-desktop-notes.md 的候选列表再编译。");
        }
    }

    // ---------------------------------------------------------------- A: 每行图标数


    private int hookGridColumns(ClassLoader cl) {
        if (cols == 0) return 0;
        int installed = 0;
        for (String cn : GRID_CLASSES) {
            Class<?> cls = Reflect.findClass(cl, cn);
            if (cls == null) continue;
            for (Method m : Reflect.findMethods(cls, new String[]{"setNumColumns", "setColumnCount",
                    "setColumns", "updateColumnCount"}, 1)) {
                try {
                    xposed.hook(m).intercept(chain -> {
                        Object arg = chain.getArgs().get(0);
                        if (arg instanceof Integer) {
                            return chain.proceed(new Object[]{cols});
                        }
                        return chain.proceed();
                    });
                    installed++;
                    Dbg.i("HOOK", "grid columns -> " + cls.getName() + "#" + m.getName());
                    break;
                } catch (Throwable t) {
                    Dbg.w("HOOK", "grid columns failed: " + t);
                }
            }
        }
        return installed;
    }

    // ---------------------------------------------------------------- B: 图标大小


    private int hookIconSize(ClassLoader cl) {
        if (iconDp == 0) return 0;
        int installed = 0;
        for (String cn : ICON_LABEL_CLASSES) {
            Class<?> cls = Reflect.findClass(cl, cn);
            if (cls == null) continue;
            Method onMeasure = Reflect.findMethod(cls, new String[]{"onMeasure"}, 2, null);
            if (onMeasure == null) continue;
            try {
                xposed.hook(onMeasure).setPriority(XposedInterface.PRIORITY_DEFAULT).intercept(chain -> {
                    Object self = chain.getThisObject();
                    Object out = chain.proceed();
                    if (self instanceof android.view.View) {
                        android.view.View v = (android.view.View) self;
                        int px = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP,
                                iconDp, v.getResources().getDisplayMetrics());
                        v.getLayoutParams();
                        android.view.View parent = (android.view.View) v.getParent();
                        if (parent != null) {
                            android.view.ViewGroup.LayoutParams lp = v.getLayoutParams();
                            if (lp != null) {
                                lp.width = px;
                                lp.height = px + px / 4;
                                v.setLayoutParams(lp);
                            }
                        }
                    }
                    return out;
                });
                installed++;
                Dbg.i("HOOK", "icon size -> " + cls.getName());
                break;
            } catch (Throwable t) {
                Dbg.w("HOOK", "icon size failed: " + t);
            }
        }
        return installed;
    }

    // ---------------------------------------------------------------- C: 抽屉窗口高度


    /**
     * 设置里的"窗口高度 60%"：把抽屉容器的 onMeasure 高度参数按百分比缩放。
     * 先缩放再 proceed，让布局自己按新高度摆放，避免事后改 LayoutParams 造成跳动。
     */
    private int hookDrawerWindow(ClassLoader cl) {
        int pct = settings.windowHeightPct();
        if (pct <= 0 || pct >= 100) return 0;
        int installed = 0;
        for (String cn : DRAWER_CLASSES) {
            Class<?> cls = Reflect.findClass(cl, cn);
            if (cls == null) continue;
            Method onMeasure = Reflect.findMethod(cls, new String[]{"onMeasure"}, 2, null);
            if (onMeasure == null) continue;
            try {
                xposed.hook(onMeasure).setPriority(XposedInterface.PRIORITY_HIGHEST).intercept(chain -> {
                    java.util.List<Object> args = chain.getArgs();
                    if (args.size() == 2 && args.get(1) instanceof Integer) {
                        int h = (Integer) args.get(1);
                        int nh = Math.max(1,
                                android.view.View.MeasureSpec.makeMeasureSpec(
                                        (int) (android.view.View.MeasureSpec.getSize(h) * pct / 100f),
                                        android.view.View.MeasureSpec.getMode(h)));
                        return chain.proceed(new Object[]{args.get(0), nh});
                    }
                    return chain.proceed();
                });
                installed++;
                Dbg.i("HOOK", "drawer window height " + pct + "% -> " + cls.getName());
                break;
            } catch (Throwable t) {
                Dbg.w("HOOK", "drawer window height failed: " + t);
            }
        }
        return installed;
    }

    // ---------------------------------------------------------------- D: 应用名 / 文字颜色


    private int hookIconLabel(ClassLoader cl) {
        if (showLabel == null && "auto".equals(settings.labelColor())) return 0;
        int installed = 0;
        String color = settings.labelColor();
        int colorInt = "white".equals(color) ? 0xFFFFFFFF : "black".equals(color) ? 0xFF000000 : 0;
        for (String cn : ICON_LABEL_CLASSES) {
            Class<?> cls = Reflect.findClass(cl, cn);
            if (cls == null) continue;
            Method setText = Reflect.findMethod(cls, new String[]{"setText"}, 1, null);
            if (setText == null) continue;
            try {
                xposed.hook(setText).intercept(chain -> {
                    Object out = chain.proceed();
                    Object self = chain.getThisObject();
                    if (self instanceof TextView) {
                        TextView tv = (TextView) self;
                        if (showLabel != null) {
                            tv.setVisibility(showLabel ? android.view.View.VISIBLE : android.view.View.GONE);
                        }
                        if (colorInt != 0) tv.setTextColor(colorInt);
                    }
                    return out;
                });
                installed++;
                Dbg.i("HOOK", "icon label -> " + cls.getName());
                break;
            } catch (Throwable t) {
                Dbg.w("HOOK", "icon label failed: " + t);
            }
        }
        return installed;
    }

    // ---------------------------------------------------------------- D: 抽屉背景模糊 / 自定义背景


    private int hookDrawerBlur(ClassLoader cl) {
        int radius = settings.blurRadius();
        final String bg = settings.backgroundImage();
        if (radius <= 0 && bg == null) return 0;
        int installed = 0;
        for (String cn : DRAWER_CLASSES) {
            Class<?> cls = Reflect.findClass(cl, cn);
            if (cls == null) continue;
            Method addView = Reflect.findMethod(cls, new String[]{"addView"}, -1, null);
            if (addView == null) continue;
            try {
                xposed.hook(addView).intercept(chain -> {
                    Object out = chain.proceed();
                    Object self = chain.getThisObject();
                    if (self instanceof android.view.View) {
                        android.view.View v = (android.view.View) self;
                        applyBackground(v, radius, bg);
                    }
                    return out;
                });
                installed++;
                Dbg.i("HOOK", "drawer background -> " + cls.getName()
                        + " (blur=" + radius + ", image=" + bg + ")");
                break;
            } catch (Throwable t) {
                Dbg.w("HOOK", "drawer background failed: " + t);
            }
        }
        return installed;
    }

    /** 自定义背景图优先；没有图就退化成半透明 + 模糊 */
    private static void applyBackground(android.view.View v, int radius, String imagePath) {
        if (imagePath != null) {
            try {
                android.graphics.Bitmap bmp = android.graphics.BitmapFactory.decodeFile(imagePath);
                if (bmp != null) {
                    v.setBackground(new android.graphics.drawable.BitmapDrawable(v.getResources(), bmp));
                    if (radius > 0) {
                        v.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(
                                radius, radius, android.graphics.Shader.TileMode.CLAMP));
                    }
                    Dbg.once("bg:" + imagePath, "BG", "custom background applied: " + imagePath);
                    return;
                }
            } catch (Throwable t) {
                Dbg.w("BG", "decode background failed: " + t);
            }
        }
        if (radius > 0) {
            try {
                v.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(
                        radius, radius, android.graphics.Shader.TileMode.CLAMP));
                v.setBackgroundColor(0x66000000);
            } catch (Throwable ignored) {
                // Android 11 及以下不支持 RenderEffect
            }
        }
    }
}