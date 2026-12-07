package com.magic.drawer;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * 玻璃拟态工具。
 *
 * 性能要点：
 *   - 模糊先降采样（1/8）再模糊，计算量降到 1/64
 *   - 用两遍一维滑动窗口模糊（O(n)），不是 O(n·r)
 *   - 全部在后台线程调用
 */
public final class GlassView {

    /** 把图缩小再模糊，最后放大 —— 便宜且效果好 */
    public static Bitmap fastBlur(Bitmap src, int radius) {
        if (src == null) return null;
        try {
            int w = src.getWidth();
            int h = src.getHeight();
            if (w <= 0 || h <= 0) return null;

            // 降采样到宽度 <= 120
            int scale = Math.max(1, w / 120);
            int sw = Math.max(1, w / scale);
            int sh = Math.max(1, h / scale);
            Bitmap small = Bitmap.createScaledBitmap(src, sw, sh, true);

            int r = Math.max(1, Math.min(24, radius));
            Bitmap blurred = boxBlurLinear(small, r);

            // 放大回原尺寸
            return Bitmap.createScaledBitmap(blurred, w, h, true);
        } catch (Throwable t) {
            return src;
        }
    }

    /** 线性时间盒式模糊：横竖各扫一遍，用滑动窗口 */
    private static Bitmap boxBlurLinear(Bitmap in, int radius) {
        int w = in.getWidth();
        int h = in.getHeight();
        int[] src = new int[w * h];
        in.getPixels(src, 0, w, 0, 0, w, h);
        int[] tmp = new int[w * h];
        int[] dst = new int[w * h];

        int win = radius * 2 + 1;

        // 横向
        for (int y = 0; y < h; y++) {
            int rowStart = y * w;
            int rSum = 0, gSum = 0, bSum = 0;
            for (int k = -radius; k <= radius; k++) {
                int x = Math.min(w - 1, Math.max(0, k));
                int c = src[rowStart + x];
                rSum += (c >> 16) & 0xFF;
                gSum += (c >> 8) & 0xFF;
                bSum += c & 0xFF;
            }
            for (int x = 0; x < w; x++) {
                tmp[rowStart + x] = ((rSum / win) << 16) | ((gSum / win) << 8) | (bSum / win);
                int xOut = Math.min(w - 1, Math.max(0, x - radius));
                int xIn = Math.min(w - 1, Math.max(0, x + radius + 1));
                int cOut = src[rowStart + xOut];
                int cIn = src[rowStart + xIn];
                rSum += ((cIn >> 16) & 0xFF) - ((cOut >> 16) & 0xFF);
                gSum += ((cIn >> 8) & 0xFF) - ((cOut >> 8) & 0xFF);
                bSum += (cIn & 0xFF) - (cOut & 0xFF);
            }
        }

        // 纵向
        for (int x = 0; x < w; x++) {
            int rSum = 0, gSum = 0, bSum = 0;
            for (int k = -radius; k <= radius; k++) {
                int y = Math.min(h - 1, Math.max(0, k));
                int c = tmp[y * w + x];
                rSum += (c >> 16) & 0xFF;
                gSum += (c >> 8) & 0xFF;
                bSum += c & 0xFF;
            }
            for (int y = 0; y < h; y++) {
                dst[y * w + x] = 0xFF000000 | ((rSum / win) << 16)
                        | ((gSum / win) << 8) | (bSum / win);
                int yOut = Math.min(h - 1, Math.max(0, y - radius));
                int yIn = Math.min(h - 1, Math.max(0, y + radius + 1));
                int cOut = tmp[yOut * w + x];
                int cIn = tmp[yIn * w + x];
                rSum += ((cIn >> 16) & 0xFF) - ((cOut >> 16) & 0xFF);
                gSum += ((cIn >> 8) & 0xFF) - ((cOut >> 8) & 0xFF);
                bSum += (cIn & 0xFF) - (cOut & 0xFF);
            }
        }

        return Bitmap.createBitmap(dst, w, h, Bitmap.Config.ARGB_8888);
    }

    /** 玻璃卡片：模糊底 + 白雾 + 顶部高光 + 描边 */
    public static Bitmap render(Bitmap blurredBg, int width, int height,
                                int radius, int tintAlpha, int strokeAlpha) {
        if (width <= 0 || height <= 0) return null;
        Bitmap out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        RectF rect = new RectF(0, 0, width, height);
        android.graphics.Path clip = new android.graphics.Path();
        clip.addRoundRect(rect, radius, radius, android.graphics.Path.Direction.CW);

        if (blurredBg != null) {
            Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
            bg.setShader(new BitmapShader(blurredBg,
                    Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
            c.save();
            c.clipPath(clip);
            c.drawRect(rect, bg);
            c.restore();
        }

        Paint tint = new Paint(Paint.ANTI_ALIAS_FLAG);
        tint.setColor(Color.argb(tintAlpha, 255, 255, 255));
        c.drawRoundRect(rect, radius, radius, tint);

        Paint gloss = new Paint(Paint.ANTI_ALIAS_FLAG);
        gloss.setShader(new LinearGradient(0, 0, 0, height * 0.45f,
                new int[]{Color.argb(64, 255, 255, 255), Color.argb(0, 255, 255, 255)},
                null, Shader.TileMode.CLAMP));
        c.save();
        c.clipPath(clip);
        c.drawRect(rect, gloss);
        c.restore();

        Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(Math.max(1.5f, width / 400f));
        stroke.setColor(Color.argb(strokeAlpha, 255, 255, 255));
        c.drawRoundRect(rect, radius, radius, stroke);

        return out;
    }
}