package com.jmreader.app;

import android.content.Context;
import android.os.Build;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 轻量日志，用于「导出日志」。 */
public final class Logs {
    private static File file;
    private static final Object LOCK = new Object();

    private Logs() {
    }

    public static void init(Context c) {
        if (file != null) return;
        file = new File(c.getFilesDir(), "jmreader.log");
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            private final Thread.UncaughtExceptionHandler def =
                    Thread.getDefaultUncaughtExceptionHandler();

            @Override
            public void uncaughtException(Thread thread, Throwable ex) {
                write("CRASH", stack(ex));
                if (def != null) def.uncaughtException(thread, ex);
            }
        });
    }

    public static File file() {
        return file;
    }

    public static void w(String tag, String msg) {
        write(tag, msg);
    }

    private static void write(String tag, String msg) {
        if (file == null) return;
        String time = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(new Date());
        synchronized (LOCK) {
            FileWriter fw = null;
            try {
                if (file.length() > 512 * 1024) {
                    File old = new File(file.getParentFile(), "jmreader.old.log");
                    if (old.exists()) old.delete();
                    file.renameTo(old);
                }
                fw = new FileWriter(file, true);
                fw.write("[" + time + "][" + tag + "] " + msg + "\n");
                fw.flush();
            } catch (Exception ignored) {
            } finally {
                if (fw != null) {
                    try {
                        fw.close();
                    } catch (Exception ignored) {
                    }
                }
            }
        }
    }

    public static String stack(Throwable t) {
        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        t.printStackTrace(pw);
        pw.flush();
        return sw.toString();
    }

    /** 清空应用内部日志（含轮转备份），返回释放的字节数；不影响已导出的日志文件。 */
    public static long clear() {
        long freed = 0;
        synchronized (LOCK) {
            if (file == null) return 0;
            freed += delete(file);
            freed += delete(new File(file.getParentFile(), "jmreader.old.log"));
        }
        return freed;
    }

    private static long delete(File f) {
        if (f == null || !f.exists()) return 0;
        long len = f.length();
        return f.delete() ? len : 0;
    }

    public static String deviceInfo() {
        return "app=禁漫阁 1.2.14\ndeveloper=TAzero\nandroid=" + Build.VERSION.RELEASE
                + " (api " + Build.VERSION.SDK_INT + ")"
                + "\nmodel=" + Build.MANUFACTURER + " " + Build.MODEL + "\n";
    }
}
