package com.flymedesk.module;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.widget.Toast;

import com.flymedesk.module.core.Config;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * 设置页（系统 PreferenceActivity）。
 *
 * 设置写入 "flymedesk" 这套 prefs，LSPosed 的 RemotePreferences 会让桌面进程实时读到。
 * 自定义背景图：选图后拷进模块私有目录，把绝对路径写进 bg_image，
 * 桌面进程只能读文件（不需要跨进程传 Uri 权限）。
 */
public class SettingsActivity extends PreferenceActivity {

    private static final int REQ_BG = 1001;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getPreferenceManager().setSharedPreferencesName(Config.PREFS);
        android.preference.PreferenceManager.setDefaultValues(this, Config.PREFS,
                MODE_PRIVATE, R.xml.settings, false);
        addPreferencesFromResource(R.xml.settings);

        bindSummary(Config.KEY_LAUNCHER_PKG);
        bindSummary(Config.KEY_BG_IMAGE);
        bindSummary(Config.KEY_QUICK_PAY);

        Preference pick = findPreference("pick_bg");
        if (pick != null) {
            pick.setOnPreferenceClickListener(p -> {
                try {
                    Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                    i.setType("image/*");
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    startActivityForResult(i, REQ_BG);
                } catch (Throwable t) {
                    Toast.makeText(this, "没有可用的相册", Toast.LENGTH_SHORT).show();
                }
                return true;
            });
        }

        Preference clear = findPreference("clear_bg");
        if (clear != null) {
            clear.setOnPreferenceClickListener(p -> {
                getSharedPreferences(Config.PREFS, MODE_PRIVATE).edit()
                        .remove(Config.KEY_BG_IMAGE).apply();
                Toast.makeText(this, "已清除自定义背景", Toast.LENGTH_SHORT).show();
                return true;
            });
        }

        Preference reset = findPreference("reset_all");
        if (reset != null) {
            reset.setOnPreferenceClickListener(p -> {
                getSharedPreferences(Config.PREFS, MODE_PRIVATE).edit().clear().apply();
                Toast.makeText(this, R.string.saved, Toast.LENGTH_SHORT).show();
                return true;
            });
        }

        Preference trace = findPreference("open_trace");
        if (trace != null) {
            trace.setOnPreferenceClickListener(p -> {
                startActivity(new Intent(this, TraceActivity.class));
                return true;
            });
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_BG || resultCode != Activity.RESULT_OK || data == null) return;
        Uri uri = data.getData();
        if (uri == null) return;
        try {
            File dir = new File(getFilesDir(), "bg");
            if (!dir.exists() && !dir.mkdirs()) throw new java.io.IOException("mkdir failed");
            File out = new File(dir, "drawer_bg");
            InputStream in = getContentResolver().openInputStream(uri);
            FileOutputStream fo = new FileOutputStream(out);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) fo.write(buf, 0, n);
            in.close();
            fo.close();
            getSharedPreferences(Config.PREFS, MODE_PRIVATE).edit()
                    .putString(Config.KEY_BG_IMAGE, out.getAbsolutePath()).apply();
            findPreference(Config.KEY_BG_IMAGE).setSummary(out.getAbsolutePath());
            Toast.makeText(this, "背景已保存，重启桌面生效", Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(this, "拷贝失败: " + t, Toast.LENGTH_LONG).show();
        }
    }

    private void bindSummary(String key) {
        Preference p = findPreference(key);
        if (p == null) return;
        if (p instanceof android.preference.EditTextPreference) {
            p.setSummary(((android.preference.EditTextPreference) p).getText());
            p.setOnPreferenceChangeListener((pref, value) -> {
                pref.setSummary(String.valueOf(value));
                return true;
            });
        } else if (p instanceof android.preference.ListPreference) {
            p.setSummary(((android.preference.ListPreference) p).getEntry());
            p.setOnPreferenceChangeListener((pref, value) -> {
                pref.setSummary(String.valueOf(value));
                return true;
            });
        } else if (p instanceof android.preference.CheckBoxPreference) {
            p.setOnPreferenceChangeListener((pref, value) -> true);
        }
    }
}