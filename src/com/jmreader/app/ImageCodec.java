package com.jmreader.app;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;

import java.io.ByteArrayOutputStream;

/** 图片解码、分块还原与压缩。 */
public final class ImageCodec {
    /** 小图走 C 原生内存置换，避免大图占用过多 Java 内存。 */
    private static final int NATIVE_MAX_PIXELS = 1000000;
    /** 还原后保存的最大像素数（RGB_565 下约 24MB），超出则等比缩小。 */
    private static final long MAX_SAVE_PIXELS = 12000000L;

    private ImageCodec() {
    }

    public static Bitmap decode(byte[] data, String photoId, String fileName, String scrambleId) {
        // 分块还原依赖原图高度：必须先按原始分辨率解码，降采样会让块边界错位（横线/重叠）
        Bitmap bm = decodeWith(data, 1);
        if (bm == null) {
            // 极少数超大图解码失败时才退化为 2 倍降采样，保证不崩溃
            bm = decodeWith(data, 2);
            Logs.w("image", "原尺寸解码失败，退化为降采样: " + fileName);
        }
        if (bm == null) return null;
        boolean gif = fileName != null && fileName.toLowerCase().endsWith(".gif");
        int num = gif ? 0 : JmUtil.scrambleNum(scrambleId, photoId, fileName);
        if (num <= 1) return shrink(bm, MAX_SAVE_PIXELS);
        int w = bm.getWidth();
        int h = bm.getHeight();
        if ((long) w * h <= NATIVE_MAX_PIXELS) {
            try {
                int[] px = new int[w * h];
                bm.getPixels(px, 0, w, 0, 0, w, h);
                NativeCodec.unscramble(px, w, h, num);
                Bitmap out = Bitmap.createBitmap(px, w, h, Bitmap.Config.RGB_565);
                bm.recycle();
                return shrink(out, MAX_SAVE_PIXELS);
            } catch (Throwable t) {
                Logs.w("image", "原生分块还原失败，改用画布: " + t.getMessage());
            }
        }
        return shrink(unscrambleByCanvas(bm, num), MAX_SAVE_PIXELS);
    }

    private static Bitmap decodeWith(byte[] data, int sample) {
        try {
            BitmapFactory.Options opt = new BitmapFactory.Options();
            opt.inPreferredConfig = Bitmap.Config.RGB_565;
            opt.inSampleSize = sample;
            return BitmapFactory.decodeByteArray(data, 0, data.length, opt);
        } catch (Throwable t) {
            return null;
        }
    }

    /** 还原后再限制保存尺寸，控制文件体积与内存占用。 */
    private static Bitmap shrink(Bitmap src, long maxPixels) {
        if (src == null) return null;
        long px = (long) src.getWidth() * src.getHeight();
        if (px <= maxPixels) return src;
        double scale = Math.sqrt((double) maxPixels / px);
        int w = Math.max(1, (int) (src.getWidth() * scale));
        int h = Math.max(1, (int) (src.getHeight() * scale));
        try {
            Bitmap out = Bitmap.createScaledBitmap(src, w, h, true);
            if (out != src) src.recycle();
            return out;
        } catch (Throwable t) {
            return src;
        }
    }

    /** 大图使用 Canvas 按行块搬移，避免再分配一整份 int 像素数组。 */
    private static Bitmap unscrambleByCanvas(Bitmap src, int num) {
        int w = src.getWidth();
        int h = src.getHeight();
        Bitmap out = null;
        try {
            out = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
            Canvas canvas = new Canvas(out);
            Paint paint = new Paint();
            paint.setFilterBitmap(false);
            paint.setAntiAlias(false);
            paint.setDither(false);
            Rect s = new Rect();
            Rect d = new Rect();
            int over = h % num;
            int base = h / num;
            for (int i = 0; i < num; i++) {
                int move = base;
                int ySrc = h - move * (i + 1) - over;
                int yDst = move * i;
                if (i == 0) {
                    move += over;
                } else {
                    yDst += over;
                }
                if (move <= 0) continue;
                if (ySrc < 0 || yDst < 0 || ySrc + move > h || yDst + move > h) continue;
                s.set(0, ySrc, w, ySrc + move);
                d.set(0, yDst, w, yDst + move);
                canvas.drawBitmap(src, s, d, paint);
            }
            src.recycle();
            return out;
        } catch (Throwable t) {
            Logs.w("image", "画布分块还原失败: " + t.getMessage());
            if (out != null && !out.isRecycled()) out.recycle();
            return src;
        }
    }

    public static byte[] jpeg(Bitmap bm, int quality) {
        Bitmap src = bm;
        Bitmap white = null;
        try {
            if (bm.hasAlpha()) {
                white = Bitmap.createBitmap(bm.getWidth(), bm.getHeight(), Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(white);
                canvas.drawColor(Color.WHITE);
                canvas.drawBitmap(bm, 0, 0, null);
                src = white;
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            src.compress(Bitmap.CompressFormat.JPEG, quality, bos);
            return bos.toByteArray();
        } catch (Throwable t) {
            return new byte[0];
        } finally {
            if (white != null) white.recycle();
        }
    }

    public static Bitmap scaled(Bitmap src, int targetWidth) {
        int w = src.getWidth();
        int h = src.getHeight();
        if (w <= targetWidth) return src;
        int nh = Math.max(1, (int) ((long) h * targetWidth / w));
        Bitmap out = null;
        try {
            out = Bitmap.createScaledBitmap(src, targetWidth, nh, true);
        } catch (Throwable ignored) {
        }
        if (out == null) return src;
        if (out != src) src.recycle();
        return out;
    }
}
