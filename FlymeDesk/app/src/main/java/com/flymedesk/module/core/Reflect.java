package com.flymedesk.module.core;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * 反射工具：Flyme 的类名/方法名在不同版本会变化（甚至同一大版本小更新也会换），
 * 所以模块不写死方法签名，而是按名字前缀 + 参数个数/类型去搜。
 */
public final class Reflect {

    private Reflect() {
    }

    // ---------------------------------------------------------------- class


    public static Class<?> findClass(ClassLoader cl, String... names) {
        for (String n : names) {
            try {
                return Class.forName(n, false, cl);
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    /** 在 cl 里按完整类名扫描，找出包前缀匹配 && 类名含关键字的类（用于 TRACE 校准） */
    public static List<Class<?>> scanClasses(ClassLoader cl, String[] packagePrefixes, String[] keywords,
                                             int limit) {
        List<Class<?>> out = new ArrayList<Class<?>>();
        try {
            java.lang.reflect.Method list = ClassLoader.class.getDeclaredMethod("listClasses");
            return out; // 不可用的内部 API，留给 TRACE 走 Activity 反射路径
        } catch (Throwable ignored) {
        }
        return out;
    }

    // ---------------------------------------------------------------- method


    /**
     * 在一个类（含父类）里按名字 + 参数个数找方法。
     *
     * @param names        候选名字，按顺序匹配（完全相等或前缀）
     * @param paramCount   参数个数；-1 = 不限
     * @param paramTypes   参数类型提示，可为 null
     */
    public static Method findMethod(Class<?> cls, String[] names, int paramCount, Class<?>[] paramTypes) {
        if (cls == null) return null;
        Class<?> c = cls;
        while (c != null && c != Object.class) {
            Method[] ms = c.getDeclaredMethods();
            // 先找完全匹配
            for (String want : names) {
                for (Method m : ms) {
                    if (!m.getName().equals(want)) continue;
                    if (paramCount >= 0 && m.getParameterCount() != paramCount) continue;
                    if (paramTypes != null && !sameTypes(m.getParameterTypes(), paramTypes)) continue;
                    m.setAccessible(true);
                    return m;
                }
            }
            // 再退化成前缀匹配
            for (String want : names) {
                for (Method m : ms) {
                    if (!m.getName().startsWith(want)) continue;
                    if (paramCount >= 0 && m.getParameterCount() != paramCount) continue;
                    m.setAccessible(true);
                    return m;
                }
            }
            c = c.getSuperclass();
        }
        return null;
    }

    public static Method findMethod(Class<?> cls, String name) {
        return findMethod(cls, new String[]{name}, -1, null);
    }

    /** 找出所有同名方法（重载） */
    public static List<Method> findMethods(Class<?> cls, String[] names, int paramCount) {
        List<Method> out = new ArrayList<Method>();
        if (cls == null) return out;
        Class<?> c = cls;
        while (c != null && c != Object.class) {
            for (Method m : c.getDeclaredMethods()) {
                if (m.isBridge() || m.isSynthetic()) continue;
                if (paramCount >= 0 && m.getParameterCount() != paramCount) continue;
                for (String n : names) {
                    if (m.getName().equals(n) || m.getName().startsWith(n)) {
                        m.setAccessible(true);
                        out.add(m);
                        break;
                    }
                }
            }
            c = c.getSuperclass();
        }
        return out;
    }

    /** 返回类型是指定类型或子类 */
    public static List<Method> findMethodsByReturn(Class<?> cls, Class<?> returnType, int paramCount) {
        List<Method> out = new ArrayList<Method>();
        if (cls == null) return out;
        Class<?> c = cls;
        while (c != null && c != Object.class) {
            for (Method m : c.getDeclaredMethods()) {
                if (m.isBridge() || m.isSynthetic()) continue;
                if (paramCount >= 0 && m.getParameterCount() != paramCount) continue;
                if (returnType.isAssignableFrom(m.getReturnType())) {
                    m.setAccessible(true);
                    out.add(m);
                }
            }
            c = c.getSuperclass();
        }
        return out;
    }

    // ---------------------------------------------------------------- field


    public static Field findField(Class<?> cls, String... names) {
        if (cls == null) return null;
        Class<?> c = cls;
        while (c != null && c != Object.class) {
            for (Field f : c.getDeclaredFields()) {
                for (String n : names) {
                    if (f.getName().equals(n) || f.getName().startsWith(n)) {
                        f.setAccessible(true);
                        return f;
                    }
                }
            }
            c = c.getSuperclass();
        }
        return null;
    }

    public static Object getField(Object obj, Field f, Object def) {
        if (obj == null || f == null) return def;
        try {
            Object v = f.get(obj);
            return v == null ? def : v;
        } catch (Throwable t) {
            return def;
        }
    }

    /** 读 int 字段，并对 Flyme 自定义的字段名做同类名兜底 */
    public static Integer getIntField(Object obj, String... names) {
        if (obj == null) return null;
        Field f = findField(obj.getClass(), names);
        if (f == null) return null;
        try {
            Object v = f.get(obj);
            if (v instanceof Integer) return (Integer) v;
            if (v instanceof Number) return ((Number) v).intValue();
        } catch (Throwable ignored) {
        }
        return null;
    }

    public static boolean setIntField(Object obj, int value, String... names) {
        if (obj == null) return false;
        Field f = findField(obj.getClass(), names);
        if (f == null) return false;
        try {
            f.setInt(obj, value);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    // ---------------------------------------------------------------- misc


    private static boolean sameTypes(Class<?>[] a, Class<?>[] b) {
        if (a.length != b.length) return false;
        for (int i = 0; i < a.length; i++) {
            if (a[i] != b[i]) return false;
        }
        return true;
    }

    public static Object invoke(Object target, Method m, Object... args) {
        if (m == null) return null;
        try {
            m.setAccessible(true);
            return m.invoke(target, args);
        } catch (Throwable t) {
            return null;
        }
    }
}