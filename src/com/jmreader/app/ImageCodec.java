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

    private ImageCodec() {
    }

    public static Bitmap decode(byte[] data, String photoId, String fileName, String scrambleId) {
        Bitmap bm = null;
        int sample = 1;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
            long pixels = (long) bounds.outWidth * bounds.outHeight;
            // 超长条漫限制解码尺寸，避免多线程下载时内存溢出
            while (pixels > 6000000L) {
                sample *= 2;
                pixels /= 4;
            }
        } catch (Throwable ignored) {
        }
        try {
            BitmapFactory.Options opt = new BitmapFactory.Options();
            opt.inPreferredConfig = Bitmap.Config.RGB_565;
            opt.inSampleSize = sample;
            bm = BitmapFactory.decodeByteArray(data, 0, data.length, opt);
        } catch (Throwable t) {
            bm = null;
        }
        if (bm == null) {
            try {
                BitmapFactory.Options opt = new BitmapFactory.Options();
                opt.inPreferredConfig = Bitmap.Config.RGB_565;
                opt.inSampleSize = Math.max(2, sample * 2);
                bm = BitmapFactory.decodeByteArray(data, 0, data.length, opt);
            } catch (Throwable t) {
                bm = null;
            }
        }
        if (bm == null) return null;
        boolean gif = fileName != null && fileName.toLowerCase().endsWith(".gif");
        int num = gif ? 0 : JmUtil.scrambleNum(scrambleId, photoId, fileName);
        if (num <= 1) return bm;
        int w = bm.getWidth();
        int h = bm.getHeight();
        if ((long) w * h <= NATIVE_MAX_PIXELS) {
            try {
                int[] px = new int[w * h];
                bm.getPixels(px, 0, w, 0, 0, w, h);
                NativeCodec.unscramble(px, w, h, num);
                Bitmap out = Bitmap.createBitmap(px, w, h, Bitmap.Config.RGB_565);
                bm.recycle();
                return out;
            } catch (Throwable t) {
                Logs.w("image", "原生分块还原失败，改用画布: " + t.getMessage());
            }
        }
        return unscrambleByCanvas(bm, num);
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
