package com.flymetakeover.module;

import android.os.Bundle;
import android.preference.EditTextPreference;
import android.preference.ListPreference;
import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.preference.PreferenceManager;
import android.widget.Toast;

import com.flymetakeover.module.core.Config;
import com.flymetakeover.module.core.Launchers;

/** 模块 ② 的设置页 */
public class SettingsActivity extends PreferenceActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getPreferenceManager().setSharedPreferencesName(Config.PREFS);
        PreferenceManager.setDefaultValues(this, Config.PREFS, MODE_PRIVATE, R.xml.settings, false);
        addPreferencesFromResource(R.xml.settings);

        bind(Config.KEY_TARGET_PKG);

        Preference apply = findPreference("apply_home");
        if (apply != null) {
            apply.setOnPreferenceClickListener(p -> {
                String target = getSharedPreferences(Config.PREFS, MODE_PRIVATE)
                        .getString(Config.KEY_TARGET_PKG, Config.DEFAULT_TARGET);
                if (!Launchers.installed(getApplicationContext(), target)) {
                    Toast.makeText(this, "未安装: " + target, Toast.LENGTH_LONG).show();
                    return true;
                }
                boolean ok = Launchers.su("cmd package set-home-activity " + target + "/"
                        + Launchers.homeActivity(getApplicationContext(), target));
                Toast.makeText(this, ok ? "已设为默认桌面" : "设置失败（需要 root）", Toast.LENGTH_LONG).show();
                return true;
            });
        }
        Preference list = findPreference("show_homes");
        if (list != null) {
            list.setOnPreferenceClickListener(p -> {
                Toast.makeText(this, "已安装桌面:\n" + String.join("\n",
                        Launchers.allHomes(getApplicationContext())), Toast.LENGTH_LONG).show();
                return true;
            });
        }
    }

    private void bind(String key) {
        Preference p = findPreference(key);
        if (p == null) return;
        if (p instanceof EditTextPreference) p.setSummary(((EditTextPreference) p).getText());
        if (p instanceof ListPreference) p.setSummary(((ListPreference) p).getEntry());
        p.setOnPreferenceChangeListener((pref, value) -> {
            if (pref instanceof EditTextPreference) pref.setSummary(String.valueOf(value));
            if (pref instanceof ListPreference) pref.setSummary(String.valueOf(value));
            return true;
        });
    }
}