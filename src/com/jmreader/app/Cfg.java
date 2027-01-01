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
    public static final String K_ZOOM = "rd_zoom";
    public static final String K_KEEP_ON = "rd_keep_on";
    public static final String K_KEEP_PROGRESS = "rd_keep_progress";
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
    public static final String K_AUTO_DEL_RECORD = "auto_del_record";
    public static final String K_ASK_DOWNLOAD = "ask_download";
    public static final String K_DEFAULT_TAB = "default_tab";
    public static final String K_CLICK_DETAIL = "click_detail";
    public static final String K_LOCK_PIN = "lock_pin";
    public static final String K_NO_SHOT = "no_shot";
    public static final String K_PINNED = "pinned";
    public static final String K_NAV_ORDER = "nav_order";
    public static final String K_NAV_HIDDEN = "nav_hidden";
    public static final String K_REC_COLS = "rec_cols";
    public static final String K_REC_CACHE = "rec_cache";
    public static final String K_REC_AUTO = "rec_auto";
    public static final String K_AUTO_UPDATE = "auto_update";
    public static final String K_LAST_UPDATE_CHECK = "last_update_check";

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

    /** 下载完成后自动删除下载记录（不删除文件）。 */
    public static boolean autoDelRecord() {
        return sp.getBoolean(K_AUTO_DEL_RECORD, false);
    }

    public static void autoDelRecord(boolean v) {
        sp.edit().putBoolean(K_AUTO_DEL_RECORD, v).apply();
    }

    /** 解析出结果后是否需要确认再开始下载。 */
    public static boolean askDownload() {
        return sp.getBoolean(K_ASK_DOWNLOAD, true);
    }

    public static void askDownload(boolean v) {
        sp.edit().putBoolean(K_ASK_DOWNLOAD, v).apply();
    }

    /** 是否记录每本漫画看到第几页，关闭后不再写入也不再恢复。 */
    public static boolean keepProgress() {
        return sp.getBoolean(K_KEEP_PROGRESS, true);
    }

    public static void keepProgress(boolean v) {
        sp.edit().putBoolean(K_KEEP_PROGRESS, v).apply();
    }

    /** 启动后默认进入的页面：0 解析 / 1 下载 / 2 阅读 / 3 设置 / 4 推荐。 */
    public static int defaultTab() {
        int v = sp.getInt(K_DEFAULT_TAB, 0);
        if (v < 0 || v > 4) v = 0;
        return v;
    }

    public static void defaultTab(int v) {
        sp.edit().putInt(K_DEFAULT_TAB, v).apply();
    }

    /** 阅读页点击漫画：true 先进入详细页，false 直接阅读。 */
    public static boolean clickDetail() {
        return sp.getBoolean(K_CLICK_DETAIL, false);
    }

    public static void clickDetail(boolean v) {
        sp.edit().putBoolean(K_CLICK_DETAIL, v).apply();
    }

    /** 四位数字应用锁，空字符串表示未开启。 */
    public static String lockPin() {
        return sp.getString(K_LOCK_PIN, "");
    }

    public static void lockPin(String v) {
        sp.edit().putString(K_LOCK_PIN, v == null ? "" : v).apply();
    }

    public static boolean noShot() {
        return sp.getBoolean(K_NO_SHOT, false);
    }

    public static void noShot(boolean v) {
        sp.edit().putBoolean(K_NO_SHOT, v).apply();
    }

    /** 置顶漫画的目录 uri 列表，最多 3 本。 */
    public static java.util.List<String> pinned() {
        java.util.List<String> out = new java.util.ArrayList<String>();
        String raw = sp.getString(K_PINNED, "");
        if (raw == null || raw.length() == 0) return out;
        for (String s : raw.split("\\|")) {
            if (s != null && s.length() > 0) out.add(s);
        }
        return out;
    }

    public static void pinned(java.util.List<String> list) {
        StringBuilder sb = new StringBuilder();
        if (list != null) {
            for (String s : list) {
                if (s == null || s.length() == 0) continue;
                if (sb.length() > 0) sb.append('|');
                sb.append(s);
            }
        }
        sp.edit().putString(K_PINNED, sb.toString()).apply();
    }

    /** 底栏顺序，逗号为分隔的页面标识。 */
    public static String navOrder() {
        return sp.getString(K_NAV_ORDER, "parse,recommend,download,library,settings");
    }

    public static void navOrder(String v) {
        sp.edit().putString(K_NAV_ORDER, v == null ? "parse,recommend,download,library,settings" : v).apply();
    }

    /** 被隐藏的底栏页面（设置页不会出现在这里）。 */
    public static java.util.List<String> navHidden() {
        java.util.List<String> out = new java.util.ArrayList<String>();
        String raw = sp.getString(K_NAV_HIDDEN, "");
        if (raw == null || raw.length() == 0) return out;
        for (String s : raw.split(",")) {
            if (s != null && s.trim().length() > 0) out.add(s.trim());
        }
        return out;
    }

    public static void navHidden(java.util.List<String> list) {
        StringBuilder sb = new StringBuilder();
        if (list != null) {
            for (String s : list) {
                if (s == null || s.length() == 0 || "settings".equals(s)) continue;
                if (sb.length() > 0) sb.append(',');
                sb.append(s);
            }
        }
        sp.edit().putString(K_NAV_HIDDEN, sb.toString()).apply();
    }

    /** 推荐页每行封面数量：2 / 3 / 4，默认 2。 */
    public static int recCols() {
        int v = sp.getInt(K_REC_COLS, 2);
        if (v < 2) v = 2;
        if (v > 4) v = 4;
        return v;
    }

    public static void recCols(int v) {
        if (v < 2) v = 2;
        if (v > 4) v = 4;
        sp.edit().putInt(K_REC_COLS, v).apply();
    }

    /** 推荐缓存：按天/周把推荐列表存到本地，进入推荐页时命中则直接用。 */
    public static boolean recCache() {
        return sp.getBoolean(K_REC_CACHE, false);
    }

    public static void recCache(boolean v) {
        sp.edit().putBoolean(K_REC_CACHE, v).apply();
    }

    /** 推荐自动刷新：进入推荐页自动解析；关闭后仅有缓存时展示，可手动刷新。 */
    public static boolean recAutoRefresh() {
        return sp.getBoolean(K_REC_AUTO, true);
    }

    public static void recAutoRefresh(boolean v) {
        sp.edit().putBoolean(K_REC_AUTO, v).apply();
    }

    /** 每天首次进入软件时自动检测更新。 */
    public static boolean autoUpdate() {
        return sp.getBoolean(K_AUTO_UPDATE, true);
    }

    public static void autoUpdate(boolean v) {
        sp.edit().putBoolean(K_AUTO_UPDATE, v).apply();
    }

    /** 上次自动检测更新的日期（yyyyMMdd）。 */
    public static String lastUpdateCheck() {
        return sp.getString(K_LAST_UPDATE_CHECK, "");
    }

    public static void lastUpdateCheck(String day) {
        sp.edit().putString(K_LAST_UPDATE_CHECK, day == null ? "" : day).apply();
    }
}
