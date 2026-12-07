package com.magic.drawer;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

/**
 * 魔法抽屉 —— 点 App 图标直接弹出这个抽屉。
 *
 * 8 项外观参数全部由 DrawerConfig 控制：
 *   图标大小 / 背景模糊 / 窗口高度 / 文字颜色 / 每行个数
 *   显示应用名 / 自定义背景 / 支付方式
 */
public class DrawerActivity extends Activity {

    /** 模糊结果缓存：壁纸和参数不变就不重算，开抽屉秒开 */
    private static Bitmap sCacheFull;
    private static Bitmap sCacheGlass;
    private static String sCacheKey;

    private DrawerConfig cfg;
    private final List<AppList.App> all = new ArrayList<AppList.App>();
    private final List<AppList.App> shown = new ArrayList<AppList.App>();
    private Adapter adapter;
    private RecyclerView grid;
    private View root, scrim, card, emptyView;
    private EditText search;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        cfg = DrawerConfig.load(this);

        Window w = getWindow();
        w.setBackgroundDrawableResource(android.R.color.transparent);
        w.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        if (Build.VERSION.SDK_INT >= 30) w.setDecorFitsSystemWindows(false);

        setContentView(R.layout.activity_drawer);
        root = findViewById(R.id.root);
        scrim = findViewById(R.id.scrim);
        card = findViewById(R.id.drawerCard);
        grid = findViewById(R.id.appGrid);
        emptyView = findViewById(R.id.emptyView);

        root.setOnClickListener(v -> finish());
        card.setOnClickListener(v -> {
        });

        // 顶部手柄：下拉关闭抽屉
        setupHandleDrag();

        findViewById(R.id.btnSettings).setOnClickListener(v -> {
            startActivity(new Intent(this, MainActivity.class));
            finish();
        });

        applyWindowHeight();
        applyGlass();

        all.addAll(AppList.load(this));
        shown.addAll(all);

        grid.setLayoutManager(new GridLayoutManager(this, cfg.columns));
        adapter = new Adapter();
        grid.setAdapter(adapter);
        grid.setItemAnimator(null);

        buildIndexBar();
        setupSearch();
        setupPay();
    }

    /** 顶部手柄：往下拖 100dp 以上就关闭抽屉 */
    private void setupHandleDrag() {
        final View handle = findViewById(R.id.handleArea);
        if (handle == null) return;
        final float[] downY = {0f};
        final boolean[] dragging = {false};
        handle.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    downY[0] = e.getRawY();
                    dragging[0] = false;
                    return true;
                case android.view.MotionEvent.ACTION_MOVE: {
                    float dy = e.getRawY() - downY[0];
                    if (dy > 0) {
                        // 跟随手指下移
                        card.setTranslationY(dy);
                        card.setAlpha(Math.max(0.35f, 1f - dy / (card.getHeight() * 0.9f)));
                        dragging[0] = true;
                    }
                    return true;
                }
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL: {
                    float dy = e.getRawY() - downY[0];
                    if (dy > dp(100)) {
                        card.animate().translationY(card.getHeight()).alpha(0f)
                                .setDuration(160).withEndAction(this::finish).start();
                    } else {
                        card.animate().translationY(0f).alpha(1f).setDuration(160).start();
                    }
                    return true;
                }
            }
            return false;
        });
    }
    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    // ------------------------------------------------------------ 外观

    /** 计算抽屉最终高度：自动模式对齐整行，手动模式用滑杆值 */
    private int computeDrawerHeight() {
        int screenH = getResources().getDisplayMetrics().heightPixels;
        if (!cfg.autoHeight) {
            return (int) (screenH * Math.max(25, Math.min(60, cfg.windowHeight)) / 100.0);
        }
        // 自动：按图标大小算一行多高，再算出能放下几行
        float d = getResources().getDisplayMetrics().density;
        int iconPx = (int) (cfg.iconSizeDp * d);
        int cellH = iconPx
                + (cfg.showAppNames ? (int) (16 * d) : 0)   // 文字高度
                + (int) (18 * d);                            // 上下 padding
        int topH = (int) (9 * d + 4 * d)      // 手柄
                + (int) (44 * d + 12 * d);    // 搜索栏
        int maxAvail = screenH - topH - (int) (30 * d);
        // 半屏上限：最多占屏幕 55%
        int halfCap = (int) (screenH * 0.55f);
        int rows = Math.max(1, (halfCap - topH) / Math.max(1, cellH));
        int needed = topH + rows * cellH;
        return Math.min(needed, halfCap);
    }

    private void applyWindowHeight() {
        ViewGroup.LayoutParams lp = card.getLayoutParams();
        lp.height = computeDrawerHeight();
        card.setLayoutParams(lp);
    }

    /** 玻璃效果：全部在后台算，先给个纯色占位，算完再替换 —— 避免卡主线程 */
    private void applyGlass() {
        // 立即显示一个安全的底（不会白屏/黑屏）
        GradientDrawable fallback = new GradientDrawable();
        fallback.setColor(0xFFF3F5F9);
        float r0 = dp(28);
        fallback.setCornerRadii(new float[]{r0, r0, r0, r0, r0, r0, r0, r0});
        card.setBackground(fallback);
        scrim.setBackgroundColor(0xFFE9EDF4);

        // 自定义背景优先（同步，只是一张图）
        if (cfg.background != null && !cfg.background.isEmpty()) {
            Drawable d = Drawable.createFromPath(cfg.background);
            if (d != null) {
                card.setBackground(d);
                scrim.setBackgroundColor(0xFF000000);
                return;
            }
        }

        final float density = getResources().getDisplayMetrics().density;
        final int cardH = computeDrawerHeight();
        final int blurVal = cfg.blurValue;

        // 命中缓存直接贴，零耗时
        String key = blurVal + "|" + cardH + "|" + getResources().getDisplayMetrics().widthPixels
                + "|" + cfg.glassEffect;
        if (sCacheKey != null && sCacheKey.equals(key)
                && sCacheFull != null && !sCacheFull.isRecycled()) {
            scrim.setBackground(new BitmapDrawable(getResources(), sCacheFull));
            if (sCacheGlass != null && !sCacheGlass.isRecycled()) {
                card.setBackground(new BitmapDrawable(getResources(), sCacheGlass));
            }
            return;
        }

        new Thread(() -> {
            try {
                Bitmap src = null;
                Drawable wp = getWallpaper();
                if (wp != null) src = drawableToBitmap(wp);
                if (src == null) return;

                // 降采样模糊（快）
                int radius = Math.max(2, blurVal / 6);
                Bitmap blurred = GlassView.fastBlur(src, radius);
                if (blurred == null) return;

                // 全屏背景：用同一张模糊图，缩放铺满
                final Bitmap fullBg = Bitmap.createScaledBitmap(blurred,
                        getResources().getDisplayMetrics().widthPixels,
                        getResources().getDisplayMetrics().heightPixels, true);

                // 半屏卡片玻璃
                final Bitmap glass = cfg.glassEffect
                        ? GlassView.render(blurred,
                        getResources().getDisplayMetrics().widthPixels,
                        cardH, (int) (28 * density), 175, 120)
                        : null;

                runOnUiThread(() -> {
                    try {
                        scrim.setBackground(new BitmapDrawable(getResources(), fullBg));
                        if (glass != null) {
                            card.setBackground(new BitmapDrawable(getResources(), glass));
                        }
                        // 写缓存
                        sCacheFull = fullBg;
                        sCacheGlass = glass;
                        sCacheKey = key;
                    } catch (Throwable ignored) {
                    }
                });
            } catch (Throwable ignored) {
            }
        }, "glass-worker").start();
    }

    /** 取壁纸，但限制到较小尺寸（避免 4K 壁纸吃掉几百 MB 内存） */
    private static Bitmap drawableToBitmap(Drawable d) {
        try {
            int maxW = 360; // 只需要模糊，分辨率够用即可
            int ow = Math.max(1, d.getIntrinsicWidth());
            int oh = Math.max(1, d.getIntrinsicHeight());
            if (ow > maxW) {
                oh = Math.max(1, (int) (oh * (float) maxW / ow));
                ow = maxW;
            }
            Bitmap bm = Bitmap.createBitmap(ow, oh, Bitmap.Config.RGB_565);
            android.graphics.Canvas c = new android.graphics.Canvas(bm);
            d.setBounds(0, 0, ow, oh);
            d.draw(c);
            return bm;
        } catch (Throwable t) {
            return null;
        }
    }

    // ------------------------------------------------------------ 搜索

    private void setupSearch() {
        search = findViewById(R.id.search);
        final View clear = findViewById(R.id.clear);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void afterTextChanged(Editable e) {
                String q = e.toString().trim();
                clear.setVisibility(q.isEmpty() ? View.GONE : View.VISIBLE);
                filter(q);
            }
        });
        clear.setOnClickListener(v -> search.setText(""));
    }

    private void filter(String q) {
        shown.clear();
        if (q.isEmpty()) {
            shown.addAll(all);
        } else {
            String lower = q.toLowerCase();
            for (AppList.App a : all) {
                if (a.label.toLowerCase().contains(lower) || a.pkg.toLowerCase().contains(lower)) {
                    shown.add(a);
                }
            }
        }
        emptyView.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);
        if (adapter != null) adapter.notifyDataSetChanged();
        grid.scrollToPosition(0);
    }

    // ------------------------------------------------------------ 索引条

    private void buildIndexBar() {
        LinearLayout bar = findViewById(R.id.indexBar);
        bar.removeAllViews();
        String letters = "#ABCDEFGHIJKLMNOPQRSTUVWXYZ";
        for (int i = 0; i < letters.length(); i++) {
            final char ch = letters.charAt(i);
            TextView t = new TextView(this);
            t.setText(String.valueOf(ch));
            t.setTextSize(9);
            t.setTextColor(0xFF9A9AA5);
            t.setGravity(android.view.Gravity.CENTER);
            t.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            t.setOnClickListener(v -> jumpTo(ch));
            bar.addView(t);
        }
    }

    private void jumpTo(char ch) {
        for (int i = 0; i < shown.size(); i++) {
            if (shown.get(i).index == ch) {
                ((GridLayoutManager) grid.getLayoutManager()).scrollToPositionWithOffset(i, 0);
                return;
            }
        }
    }

    // ------------------------------------------------------------ 支付

    private void setupPay() {
        LinearLayout box = findViewById(R.id.payBox);
        box.removeAllViews();
        addPay(box, "wechat", "微", 0xFF07C160);
        addPay(box, "alipay", "支", 0xFF1677FF);
        addPay(box, "unionpay", "银", 0xFFE4393C);
    }

    private void addPay(LinearLayout box, final String key, String txt, int color) {
        if (!cfg.hasPay(key)) return;
        final TextView tv = new TextView(this);
        tv.setText(txt);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(13);
        tv.setGravity(android.view.Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setShape(GradientDrawable.OVAL);
        tv.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams((int) dp(38), (int) dp(38));
        lp.leftMargin = (int) dp(6);
        tv.setLayoutParams(lp);
        tv.setOnClickListener(v -> launchPay(key));
        box.addView(tv);
    }

    private void launchPay(String key) {
        String pkg = "wechat".equals(key) ? "com.tencent.mm"
                : "alipay".equals(key) ? "com.eg.android.AlipayGphone"
                : "com.unionpay";
        Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
        if (i != null) startActivity(i);
        finish();
    }

    // ------------------------------------------------------------ Adapter

    private class Adapter extends RecyclerView.Adapter<Adapter.VH> {

        class VH extends RecyclerView.ViewHolder {
            ImageView icon;
            TextView label;

            VH(View v) {
                super(v);
                icon = v.findViewById(R.id.icon);
                label = v.findViewById(R.id.label);
            }
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_app, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int pos) {
            final AppList.App a = shown.get(pos);
            if (a.icon != null) h.icon.setImageDrawable(a.icon);

            // 液态玻璃底座 56dp，图标按配置缩放但不超过底座
            float d = getResources().getDisplayMetrics().density;
            int basePx = (int) (56 * d);
            int iconPx = (int) (cfg.iconSizeDp * d);
            int wrapPx = Math.max(basePx, iconPx + (int) (8 * d));
            View wrap = h.itemView.findViewById(R.id.iconWrap);
            if (wrap != null) {
                ViewGroup.LayoutParams wlp = wrap.getLayoutParams();
                wlp.width = wrapPx;
                wlp.height = wrapPx;
                wrap.setLayoutParams(wlp);
            }
            ViewGroup.LayoutParams lp = h.icon.getLayoutParams();
            lp.width = Math.min(iconPx, wrapPx - (int) (8 * d));
            lp.height = Math.min(iconPx, wrapPx - (int) (8 * d));
            h.icon.setLayoutParams(lp);

            h.label.setText(a.label);
            // 白字在浅色抽屉上看不清 -> 自动转深色
            int tc = cfg.textColor == 1 ? 0xFF2A2F3A : cfg.textColorValue(0xFF2A2F3A);
            h.label.setTextColor(tc);
            h.label.setVisibility(cfg.showAppNames ? View.VISIBLE : View.GONE);

            h.itemView.setOnClickListener(v -> open(a));
        }

        @Override
        public int getItemCount() {
            return shown.size();
        }
    }

    private void open(AppList.App a) {
        try {
            ComponentName cn = ComponentName.unflattenFromString(a.component);
            Intent i = new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(cn)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                            | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            startActivity(i);
        } catch (Throwable t) {
            try {
                Intent i = getPackageManager().getLaunchIntentForPackage(a.pkg);
                if (i != null) {
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);
                }
            } catch (Throwable ignored) {
            }
        }
        finish();
    }

    @Override
    public void onBackPressed() {
        finish();
    }
}