package com.flymedesk.module;

import android.app.Activity;
import android.os.Bundle;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/** 读取最近一次 logcat 里的 FlymeDesk 日志（不需要 root） */
public class TraceActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        TextView tv = new TextView(this);
        tv.setTextSize(11f);
        tv.setPadding(24, 24, 24, 24);
        ScrollView sv = new ScrollView(this);
        sv.addView(tv);
        setContentView(sv);
        tv.setText(readLogcat());
    }

    private String readLogcat() {
        StringBuilder sb = new StringBuilder();
        Process p = null;
        try {
            p = Runtime.getRuntime().exec(new String[]{"logcat", "-d", "-s", "FlymeDesk"});
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String line;
            while ((line = r.readLine()) != null) {
                sb.append(line).append('\n');
            }
        } catch (Throwable t) {
            sb.append("logcat 读取失败（部分系统限制）: ").append(t).append('\n');
            sb.append("请改用 adb logcat -s FlymeDesk\n");
        } finally {
            if (p != null) p.destroy();
        }
        if (sb.length() == 0) sb.append("暂无日志。打开桌面抽屉后再来查看。\n");
        return sb.toString();
    }
}