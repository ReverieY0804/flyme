package com.flymetakeover.module.core;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/** 反射工具：按名字前缀 + 参数个数搜方法，避免写死 Flyme / 第三方桌面的具体签名 */
public final class Reflect {

    private Reflect() {
    }

    public static Class<?> findClass(ClassLoader cl, String... names) {
        for (String n : names) {
            try {
                return Class.forName(n, false, cl);
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    public static Method findMethod(Class<?> cls, String[] names, int paramCount, Class<?>[] types) {
        if (cls == null) return null;
        Class<?> c = cls;
        while (c != null && c != Object.class) {
            for (String want : names) {
                for (Method m : c.getDeclaredMethods()) {
                    if (!m.getName().equals(want)) continue;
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