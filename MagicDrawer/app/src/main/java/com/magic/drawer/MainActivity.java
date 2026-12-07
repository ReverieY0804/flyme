package com.magic.drawer;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * 设置页 —— 全部用原生控件，避免 Material 库的内存与卡顿开销。
 */
public class MainActivity extends AppCompatActivity {

    private static final int REQ_BG = 3001;

    private DrawerConfig cfg;
    private TextView gestureDesc, iconSizeValue, blurValue, heightValue, bgValue, payValue;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_main);
        cfg = DrawerConfig.load(this);

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());

        bindFloating();
        bindGesture();
        bindAppearance();
        bindSegments();
        bindBackground();
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        cfg = DrawerConfig.load(this);
        refresh();
    }

    private void toast(String m) {
        Toast.makeText(this, m, Toast.LENGTH_SHORT).show();
    }

    private boolean canOverlay() {
        return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this);
    }

    private boolean floatingOn() {
        return DrawerConfig.bool(sp(), "floating", false);
    }

    private boolean gestureOn() {
        return DrawerConfig.bool(sp(), "gesture", false);
    }

    private android.content.SharedPreferences sp() {
        return getSharedPreferences(DrawerConfig.PREFS, MODE_PRIVATE);
    }

    // ------------------------------------------------------------ 打开方式

    private void bindFloating() {
        Switch sw = findViewById(R.id.swFloating);
        sw.setOnCheckedChangeListener((btn, on) -> {
            if (on != floatingOn()) toggleFloating();
        });
        findViewById(R.id.rowFloating).setOnClickListener(v -> {
            Switch s = findViewById(R.id.swFloating);
            s.setChecked(!s.isChecked());
        });
    }

    private void toggleFloating() {
        if (!canOverlay()) {
            requestOverlay();
            return;
        }
        Intent svc = new Intent(this, FloatingService.class);
        if (floatingOn()) {
            stopService(svc);
            sp().edit().putBoolean("floating", false).apply();
            toast("悬浮球已关闭");
        } else {
            startForegroundService(svc);
            sp().edit().putBoolean("floating", true).apply();
            toast("悬浮球已开启，点它打开抽屉");
        }
        refresh();
    }

    private void requestOverlay() {
        new AlertDialog.Builder(this)
                .setTitle("需要悬浮窗权限")
                .setMessage("开启后才能在任意界面显示悬浮球或手势区。")
                .setPositiveButton("去开启", (d, w) -> startActivity(
                        new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:" + getPackageName()))))
                .setNegativeButton("取消", null)
                .show();
        refresh();
    }

    private void bindGesture() {
        ((Switch) findViewById(R.id.swGesture)).setOnCheckedChangeListener((btn, on) -> {
            if (on != gestureOn()) toggleGesture();
        });
        findViewById(R.id.rowGesture).setOnClickListener(v -> {
            if (!gestureOn()) {
                Switch s = findViewById(R.id.swGesture);
                s.setChecked(!s.isChecked());
            } else {
                startActivity(new Intent(this, GestureSettingsActivity.class));
            }
        });
    }

    private void toggleGesture() {
        if (!canOverlay()) {
            requestOverlay();
            return;
        }
        Intent svc = new Intent(this, GestureService.class);
        if (gestureOn()) {
            stopService(svc);
            sp().edit().putBoolean("gesture", false).apply();
            toast("手势已关闭");
        } else {
            startForegroundService(svc);
            sp().edit().putBoolean("gesture", true).apply();
            toast("手势已开启");
        }
        refresh();
    }

    // ------------------------------------------------------------ 外观

    private void bindAppearance() {
        Switch names = findViewById(R.id.swNames);
        names.setChecked(cfg.showAppNames);
        names.setOnCheckedChangeListener((b, on) -> {
            cfg.showAppNames = on;
            cfg.save(this);
        });

        SeekBar sbIcon = findViewById(R.id.sbIconSize);
        sbIcon.setMax(60);
        sbIcon.setProgress(Math.max(0, Math.min(60, cfg.iconSizeDp - 36)));
        sbIcon.setOnSeekBarChangeListener(new SimpleSeek() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                int v = 36 + p;
                iconSizeValue.setText(v + "dp");
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                cfg.iconSizeDp = 36 + s.getProgress();
                cfg.save(MainActivity.this);
            }
        });

        SeekBar sbBlur = findViewById(R.id.sbBlur);
        sbBlur.setMax(100);
        sbBlur.setProgress(Math.max(0, Math.min(100, cfg.blurValue)));
        sbBlur.setOnSeekBarChangeListener(new SimpleSeek() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                blurValue.setText(String.valueOf(p));
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                cfg.blurValue = s.getProgress();
                cfg.save(MainActivity.this);
            }
        });

        SeekBar sbHeight = findViewById(R.id.sbHeight);
        sbHeight.setMax(35);
        sbHeight.setProgress(Math.max(0, Math.min(35, cfg.windowHeight - 25)));
        sbHeight.setOnSeekBarChangeListener(new SimpleSeek() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                heightValue.setText((25 + p) + "%");
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                cfg.windowHeight = 25 + s.getProgress();
                cfg.save(MainActivity.this);
            }
        });

        Switch auto = findViewById(R.id.swAuto);
        auto.setChecked(cfg.autoHeight);
        auto.setOnCheckedChangeListener((b, on) -> {
            cfg.autoHeight = on;
            cfg.save(this);
        });
    }

    private static class SimpleSeek implements SeekBar.OnSeekBarChangeListener {
        @Override
        public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
        }

        @Override
        public void onStartTrackingTouch(SeekBar seekBar) {
        }

        @Override
        public void onStopTrackingTouch(SeekBar seekBar) {
        }
    }

    // ------------------------------------------------------------ 分段

    private void bindSegments() {
        LinearLayout segCols = findViewById(R.id.segColumns);
        buildSeg(segCols, new String[]{"4 个", "5 个", "6 个"}, cfg.columns - 4, idx -> {
            cfg.columns = idx + 4;
            cfg.save(this);
        });

        LinearLayout segColor = findViewById(R.id.segColor);
        buildSeg(segColor, new String[]{"自动", "白色", "黑色"}, cfg.textColor, idx -> {
            cfg.textColor = idx;
            cfg.save(this);
        });
    }

    private void buildSeg(LinearLayout seg, final String[] labels, int selected, final IntCb cb) {
        seg.removeAllViews();
        final TextView[] items = new TextView[labels.length];
        final int[] cur = {selected};
        float d = getResources().getDisplayMetrics().density;
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView t = new TextView(this);
            t.setText(labels[i]);
            t.setTextSize(14);
            t.setGravity(android.view.Gravity.CENTER);
            t.setClickable(true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            lp.setMargins((int) (3 * d), (int) (3 * d), (int) (3 * d), (int) (3 * d));
            t.setLayoutParams(lp);
            t.setOnClickListener(v -> {
                cur[0] = idx;
                paintSeg(items, cur[0]);
                cb.on(idx);
            });
            items[i] = t;
            seg.addView(t);
        }
        paintSeg(items, cur[0]);
    }

    private void paintSeg(TextView[] items, int sel) {
        for (int i = 0; i < items.length; i++) {
            if (i == sel) {
                items[i].setBackgroundResource(R.drawable.seg_item_on);
                items[i].setTextColor(0xFF141418);
                items[i].setTypeface(null, android.graphics.Typeface.BOLD);
            } else {
                items[i].setBackgroundColor(Color.TRANSPARENT);
                items[i].setTextColor(0xFF9A9AA5);
                items[i].setTypeface(null, android.graphics.Typeface.NORMAL);
            }
        }
    }

    private interface IntCb {
        void on(int v);
    }

    // ------------------------------------------------------------ 背景/支付

    private void bindBackground() {
        findViewById(R.id.rowBg).setOnClickListener(v -> pickBg());
        findViewById(R.id.rowPay).setOnClickListener(v -> pickPay());
    }

    private void pickBg() {
        String st = cfg.background == null || cfg.background.isEmpty() ? "未设置" : "已设置";
        new AlertDialog.Builder(this)
                .setTitle("自定义背景 · " + st)
                .setItems(new String[]{"从相册选择", "恢复默认"}, (d, w) -> {
                    if (w == 0) {
                        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                        i.setType("image/*");
                        startActivityForResult(i, REQ_BG);
                    } else {
                        cfg.background = "";
                        cfg.save(this);
                        refresh();
                    }
                })
                .show();
    }

    private void pickPay() {
        final String[] keys = {"wechat", "alipay", "unionpay"};
        final String[] names = {"微信", "支付宝", "云闪付"};
        boolean[] chk = {cfg.hasPay(keys[0]), cfg.hasPay(keys[1]), cfg.hasPay(keys[2])};
        new AlertDialog.Builder(this)
                .setTitle("支付方式")
                .setMultiChoiceItems(names, chk, (d, w, c) -> chk[w] = c)
                .setPositiveButton("保存", (d, w) -> {
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < keys.length; i++) {
                        if (chk[i]) {
                            if (sb.length() > 0) sb.append(',');
                            sb.append(keys[i]);
                        }
                    }
                    cfg.payMethods = sb.toString();
                    cfg.save(this);
                    refresh();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_BG || res != RESULT_OK || data == null || data.getData() == null) return;
        try {
            InputStream in = getContentResolver().openInputStream(data.getData());
            Bitmap bmp = BitmapFactory.decodeStream(in);
            if (in != null) in.close();
            if (bmp == null) return;
            // 压缩到合理尺寸
            int max = 1080;
            if (bmp.getWidth() > max) {
                int nh = (int) (bmp.getHeight() * (float) max / bmp.getWidth());
                bmp = Bitmap.createScaledBitmap(bmp, max, nh, true);
            }
            File f = new File(getFilesDir(), "bg.jpg");
            FileOutputStream fo = new FileOutputStream(f);
            bmp.compress(Bitmap.CompressFormat.JPEG, 88, fo);
            fo.close();
            cfg.background = f.getAbsolutePath();
            cfg.save(this);
            refresh();
            toast("背景已保存");
        } catch (Throwable t) {
            toast("设置失败");
        }
    }

    // ------------------------------------------------------------ 刷新

    private void refresh() {
        ((Switch) findViewById(R.id.swFloating)).setChecked(floatingOn());
        ((Switch) findViewById(R.id.swGesture)).setChecked(gestureOn());

        gestureDesc = findViewById(R.id.gestureDesc);
        String gl = sp().getString("gestures", "three_up");
        gestureDesc.setText(gestureOn() ? readable(gl) : "点击选择手势");

        iconSizeValue = findViewById(R.id.iconSizeValue);
        iconSizeValue.setText(cfg.iconSizeDp + "dp");

        blurValue = findViewById(R.id.blurValue);
        blurValue.setText(String.valueOf(cfg.blurValue));

        heightValue = findViewById(R.id.heightValue);
        heightValue.setText(cfg.windowHeight + "%");

        bgValue = findViewById(R.id.bgValue);
        bgValue.setText(cfg.background == null || cfg.background.isEmpty() ? "未设置" : "已设置");

        payValue = findViewById(R.id.payValue);
        StringBuilder sb = new StringBuilder();
        if (cfg.hasPay("wechat")) sb.append("微信 ");
        if (cfg.hasPay("alipay")) sb.append("支付宝 ");
        if (cfg.hasPay("unionpay")) sb.append("云闪付");
        payValue.setText(sb.length() == 0 ? "未选择" : sb.toString().trim());
    }

    private String readable(String keys) {
        if (keys == null || keys.isEmpty()) return "未选择手势";
        StringBuilder sb = new StringBuilder();
        if (keys.contains("three_up")) sb.append("三指上滑 ");
        if (keys.contains("three_down")) sb.append("三指下滑 ");
        if (keys.contains("two_up")) sb.append("双指上滑 ");
        if (keys.contains("double_tap")) sb.append("双击边缘 ");
        if (keys.contains("long_press")) sb.append("长按边缘");
        String s = sb.toString().trim();
        return s.isEmpty() ? "未选择手势" : s;
    }
}