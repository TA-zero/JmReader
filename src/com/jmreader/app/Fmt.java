package com.jmreader.app;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 数值格式化。 */
public final class Fmt {
    private Fmt() {
    }

    public static String size(long bytes) {
        if (bytes < 1024) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024) return one(kb) + " KB";
        double mb = kb / 1024.0;
        if (mb < 1024) return one(mb) + " MB";
        return one(mb / 1024.0) + " GB";
    }

    public static String speed(long bytesPerSec) {
        return size(bytesPerSec) + "/s";
    }

    private static String one(double v) {
        return String.format(Locale.US, "%.1f", v);
    }

    public static String clock() {
        return new SimpleDateFormat("HH:mm", Locale.US).format(new Date());
    }

    public static String dateTime(long ts) {
        return new SimpleDateFormat("MM-dd HH:mm", Locale.US).format(new Date(ts));
    }
}
