package com.jmreader.app;

import android.content.Context;
import android.content.SharedPreferences;

/** 应用设置存取。 */
public final class Cfg {
    private static SharedPreferences sp;

    public static final String K_THREADS = "threads";
    public static final String K_MAX_TASKS = "max_tasks";
    public static final String K_SPEED_KB = "speed_kb";
    public static final String K_RETRY = "retry";
    public static final String K_WAKELOCK = "wakelock";
    public static final String K_NOTIFY = "notify";
    public static final String K_NO_MEDIA = "no_media";
    public static final String K_AUTO_DOMAIN = "auto_domain";
    public static final String K_TREE = "tree_uri";
    public static final String K_THEME_MODE = "theme_mode";
    public static final String K_ACCENT = "accent";
    public static final String K_ORIENT = "rd_orient";
    public static final String K_DIRECTION = "rd_direction";
    public static final String K_SCALE = "rd_scale";
    public static final String K_KEEP_ON = "rd_keep_on";
    public static final String K_SHOW_PROGRESS = "rd_progress";
    public static final String K_PAGE_GAP = "rd_gap";
    public static final String K_VOL_KEYS = "rd_vol";
    public static final String K_INVERT_VOL = "rd_vol_invert";
    public static final String K_FULLSCREEN = "rd_fullscreen";
    public static final String K_CUSTOM_BRIGHT = "rd_custom_bright";
    public static final String K_BRIGHTNESS = "rd_brightness";
    public static final String K_LIB_COLS = "lib_cols";
    public static final String K_LIB_SORT = "lib_sort";
    public static final String K_TASKS = "tasks_json";

    private Cfg() {
    }

    public static void init(Context c) {
        if (sp == null) {
            sp = c.getApplicationContext().getSharedPreferences("jmreader", Context.MODE_PRIVATE);
        }
    }

    public static int threads() {
        int v = sp.getInt(K_THREADS, 16);
        if (v < 1) v = 1;
        if (v > 64) v = 64;
        return v;
    }

    public static void threads(int v) {
        sp.edit().putInt(K_THREADS, v).apply();
    }

    public static int maxTasks() {
        int v = sp.getInt(K_MAX_TASKS, 2);
        return v < 1 ? 1 : v;
    }

    public static void maxTasks(int v) {
        sp.edit().putInt(K_MAX_TASKS, v).apply();
    }

    public static int speedKb() {
        return sp.getInt(K_SPEED_KB, 0);
    }

    public static void speedKb(int v) {
        sp.edit().putInt(K_SPEED_KB, Math.max(0, v)).apply();
    }

    public static int retry() {
        return sp.getInt(K_RETRY, 3);
    }

    public static void retry(int v) {
        sp.edit().putInt(K_RETRY, v).apply();
    }

    public static boolean wakelock() {
        return sp.getBoolean(K_WAKELOCK, true);
    }

    public static void wakelock(boolean v) {
        sp.edit().putBoolean(K_WAKELOCK, v).apply();
    }

    public static boolean notifyBar() {
        return sp.getBoolean(K_NOTIFY, true);
    }

    public static void notifyBar(boolean v) {
        sp.edit().putBoolean(K_NOTIFY, v).apply();
    }

    public static boolean noMedia() {
        return sp.getBoolean(K_NO_MEDIA, true);
    }

    public static void noMedia(boolean v) {
        sp.edit().putBoolean(K_NO_MEDIA, v).apply();
    }

    /** 自动测速并选择最快的解析/图片线路。 */
    public static boolean autoDomain() {
        return sp.getBoolean(K_AUTO_DOMAIN, true);
    }

    public static void autoDomain(boolean v) {
        sp.edit().putBoolean(K_AUTO_DOMAIN, v).apply();
    }

    public static String tree() {
        return sp.getString(K_TREE, "");
    }

    public static void tree(String v) {
        sp.edit().putString(K_TREE, v == null ? "" : v).apply();
    }

    public static int themeMode() {
        return sp.getInt(K_THEME_MODE, 0);
    }

    public static void themeMode(int v) {
        sp.edit().putInt(K_THEME_MODE, v).apply();
    }

    public static String accent() {
        return sp.getString(K_ACCENT, "#365285");
    }

    public static void accent(String v) {
        sp.edit().putString(K_ACCENT, v).apply();
    }

    public static int rdInt(String key, int def) {
        return sp.getInt(key, def);
    }

    public static void setRdInt(String key, int v) {
        sp.edit().putInt(key, v).apply();
    }

    public static boolean rdBool(String key, boolean def) {
        return sp.getBoolean(key, def);
    }

    public static void setRdBool(String key, boolean v) {
        sp.edit().putBoolean(key, v).apply();
    }

    /** 阅读页每行显示的封面数量：2 / 3 / 4，默认 2。 */
    public static int libCols() {
        int v = sp.getInt(K_LIB_COLS, 2);
        if (v < 2) v = 2;
        if (v > 4) v = 4;
        return v;
    }

    public static void libCols(int v) {
        if (v < 2) v = 2;
        if (v > 4) v = 4;
        sp.edit().putInt(K_LIB_COLS, v).apply();
    }

    /** 阅读页排序方式：0 按时间最新在前（默认），1 按时间最早在前，2 按标题（原排序）。 */
    public static int libSort() {
        int v = sp.getInt(K_LIB_SORT, 0);
        if (v < 0 || v > 2) v = 0;
        return v;
    }

    public static void libSort(int v) {
        if (v < 0 || v > 2) v = 0;
        sp.edit().putInt(K_LIB_SORT, v).apply();
    }

    public static String tasksJson() {
        return sp.getString(K_TASKS, "[]");
    }

    public static void tasksJson(String v) {
        sp.edit().putString(K_TASKS, v).apply();
    }
}
