package com.jmreader.app;

/** 原生库封装：MD5 与图片分块还原。未加载时自动使用 Java 实现。 */
public final class NativeCodec {
    private static boolean loaded = false;

    static {
        try {
            System.loadLibrary("jmcore");
            loaded = true;
        } catch (Throwable t) {
            loaded = false;
        }
    }

    private NativeCodec() {
    }

    public static boolean nativeReady() {
        return loaded;
    }

    private static native String nativeMd5(byte[] data);

    private static native void nativeUnscramble(int[] pixels, int width, int height, int num);

    public static String md5Hex(byte[] data) {
        if (loaded) {
            try {
                String s = nativeMd5(data);
                if (s != null && s.length() == 32) return s;
            } catch (Throwable ignored) {
            }
        }
        return Crypto.md5Hex(data);
    }

    public static void unscramble(int[] pixels, int width, int height, int num) {
        if (num <= 0) return;
        if (loaded) {
            try {
                nativeUnscramble(pixels, width, height, num);
                return;
            } catch (Throwable ignored) {
            }
        }
        javaUnscramble(pixels, width, height, num);
    }

    public static void javaUnscramble(int[] pixels, int w, int h, int num) {
        if (num <= 1) return;
        long total = (long) w * h;
        if (total > pixels.length) return;
        int over = h % num;
        int moveBase = h / num;
        if (moveBase <= 0) return;
        int[] src = pixels.clone();
        for (int i = 0; i < num; i++) {
            int move = moveBase;
            int ySrc = h - (move * (i + 1)) - over;
            int yDst = move * i;
            if (i == 0) {
                move += over;
            } else {
                yDst += over;
            }
            if (move <= 0) continue;
            System.arraycopy(src, ySrc * w, pixels, yDst * w, move * w);
        }
    }
}
