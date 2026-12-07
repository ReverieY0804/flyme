package com.magic.drawer;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.util.Log;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** 应用列表加载 */
public final class AppList {

    private static final String TAG = "MagicDrawer";

    public static final class App {
        public String label;
        public String pkg;
        public String component;
        public Drawable icon;
        public char index;
    }

    private AppList() {
    }

    public static List<App> load(Context ctx) {
        List<App> out = new ArrayList<App>();
        PackageManager pm = ctx.getPackageManager();
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> list;
        try {
            list = pm.queryIntentActivities(i, PackageManager.MATCH_ALL);
        } catch (Throwable t) {
            list = pm.queryIntentActivities(i, 0);
        }
        if (list == null) list = new ArrayList<ResolveInfo>();
        Log.i(TAG, "resolved launcher activities: " + list.size());

        String self = ctx.getPackageName();
        for (ResolveInfo ri : list) {
            if (ri == null || ri.activityInfo == null) continue;
            ApplicationInfo ai = ri.activityInfo.applicationInfo;
            if (ai == null) continue;
            if (self.equals(ai.packageName)) continue;

            App a = new App();
            try {
                CharSequence lb = ri.loadLabel(pm);
                a.label = lb == null ? ai.packageName : lb.toString();
            } catch (Throwable t) {
                a.label = ai.packageName;
            }
            a.pkg = ai.packageName;
            a.component = ri.activityInfo.packageName + "/" + ri.activityInfo.name;
            try {
                a.icon = ri.loadIcon(pm);
            } catch (Throwable t) {
                try {
                    a.icon = pm.getApplicationIcon(ai);
                } catch (Throwable ignored) {
                }
            }
            a.index = sortChar(a.label);
            out.add(a);
        }
        Log.i(TAG, "app entries: " + out.size());

        final Collator coll = Collator.getInstance(Locale.CHINA);
        Collections.sort(out, new Comparator<App>() {
            @Override
            public int compare(App x, App y) {
                if (x.index != y.index) {
                    if (x.index == '#') return 1;
                    if (y.index == '#') return -1;
                    return x.index < y.index ? -1 : 1;
                }
                return coll.compare(x.label, y.label);
            }
        });
        return out;
    }

    /** 中文按拼音首字母，用一个简化的汉字首字母表 */
    private static char sortChar(String label) {
        if (label == null || label.isEmpty()) return '#';
        char c = label.charAt(0);
        if (c >= 'a' && c <= 'z') return (char) (c - 32);
        if (c >= 'A' && c <= 'Z') return c;
        if (c >= '0' && c <= '9') return '#';

        // 常用汉字首字母（不追求全量，够排序用）
        String table = "阿啊哎哀爱安暗昂奥八巴拔白百败班板版办半帮包保宝报北备背本比笔必毕边变标表别"
                + "宾冰并波博补不布步部擦才材财采彩菜参残仓藏操草册侧测层插查茶产常长厂场超朝潮车"
                + "彻沉陈称城成承程吃持池迟充冲虫抽丑出初除厨础储处触川穿传船窗床创吹春纯词磁慈辞"
                + "次刺从粗促村存错答达打大呆代带待袋单担但蛋当党档刀导岛到盗道得德的灯登等低敌底"
                + "地弟第点电店垫吊调跌叠丁顶订定丢东冬懂动都豆毒独读堵度端短段断堆队对吨蹲多夺朵"
                + "俄额恶儿耳二发法翻凡反饭方房防访放飞非肥匪费分纷粉份奋丰风封疯峰锋冯缝否夫肤服"
                + "浮符幅福抚府辅腐父付妇负附复副富父";
        if (table.indexOf(c) >= 0) {
            int pos = table.indexOf(c);
            // 粗略分组：每 20 个汉字推进一个字母
            int idx = Math.min(25, pos / (table.length() / 26));
            return (char) ('A' + idx);
        }
        return '#';
    }
}