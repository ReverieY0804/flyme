package com.magic.drawer;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** 快捷方式入口：直接打开抽屉后立即结束自己 */
public class DrawerShortcutActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        startActivity(new Intent(this, DrawerActivity.class));
        finish();
    }
}