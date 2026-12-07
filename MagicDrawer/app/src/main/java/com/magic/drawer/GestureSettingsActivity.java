package com.magic.drawer;

import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 手势选择页 —— 勾选后立即生效。
 */
public class GestureSettingsActivity extends AppCompatActivity {

    private static final Map<String, String> GESTURES = new LinkedHashMap<String, String>();

    static {
        GESTURES.put("three_up", "三指上滑");
        GESTURES.put("three_down", "三指下滑");
        GESTURES.put("two_up", "双指上滑");
        GESTURES.put("double_tap", "双击屏幕边缘");
        GESTURES.put("long_press", "长按屏幕边缘");
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_gestures);
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());

        LinearLayout host = findViewById(R.id.host);
        String enabled = getSharedPreferences(DrawerConfig.PREFS, MODE_PRIVATE)
                .getString("gestures", "three_up");

        boolean first = true;
        float d = getResources().getDisplayMetrics().density;
        for (final Map.Entry<String, String> e : GESTURES.entrySet()) {
            if (!first) {
                View div = new View(this);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, 1);
                dlp.leftMargin = (int) (18 * d);
                dlp.rightMargin = (int) (18 * d);
                div.setLayoutParams(dlp);
                div.setBackgroundColor(0xFFF3F4F7);
                host.addView(div);
            }
            first = false;

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.setMinimumHeight((int) (56 * d));
            row.setPadding((int) (18 * d), (int) (10 * d), (int) (18 * d), (int) (10 * d));

            TextView title = new TextView(this);
            title.setText(e.getValue());
            title.setTextSize(15);
            title.setTextColor(0xFF141418);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            title.setLayoutParams(tlp);
            row.addView(title);

            Switch sw = new Switch(this);
            sw.setChecked(enabled != null && enabled.contains(e.getKey()));
            sw.setOnCheckedChangeListener((btn, on) -> toggle(e.getKey(), on));
            row.addView(sw);

            // 点整行也能切
            row.setOnClickListener(v -> sw.setChecked(!sw.isChecked()));
            host.addView(row);
        }
    }

    private void toggle(String key, boolean on) {
        android.content.SharedPreferences sp =
                getSharedPreferences(DrawerConfig.PREFS, MODE_PRIVATE);
        String cur = sp.getString("gestures", "three_up");
        if (cur == null) cur = "";
        java.util.LinkedHashSet<String> set = new java.util.LinkedHashSet<String>();
        for (String s : cur.split(",")) {
            if (!s.trim().isEmpty()) set.add(s.trim());
        }
        if (on) set.add(key);
        else set.remove(key);

        StringBuilder sb = new StringBuilder();
        for (String s : set) {
            if (sb.length() > 0) sb.append(',');
            sb.append(s);
        }
        sp.edit().putString("gestures", sb.toString()).apply();

        // 重启手势服务
        try {
            stopService(new android.content.Intent(this, GestureService.class));
            if (DrawerConfig.bool(sp, "gesture", false)) {
                startForegroundService(new android.content.Intent(this, GestureService.class));
            }
        } catch (Throwable ignored) {
        }
    }
}