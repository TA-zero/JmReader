package com.jmreader.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** 收藏与自定义标签：标签名、漫画归属与上次打开的标签都保存在本地。 */
public final class CollectionStore {
    public static final String TAB_ALL = "所有";
    public static final String TAB_FAV = "收藏";

    private static final String K_LABELS = "col_labels";
    private static final String K_FAV = "col_fav";
    private static final String K_LABEL_MAP = "col_label_map";
    private static final String K_LAST = "col_last_tab";

    private CollectionStore() {
    }

    private static SharedPreferences sp() {
        return Ctx.app().getSharedPreferences("jmreader", Context.MODE_PRIVATE);
    }

    /** 用户自建标签（不含「所有」「收藏」）。 */
    public static List<String> labels() {
        List<String> out = new ArrayList<String>();
        try {
            JSONArray arr = new JSONArray(sp().getString(K_LABELS, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                String s = arr.optString(i, "").trim();
                if (s.length() > 0 && !s.equals(TAB_ALL) && !s.equals(TAB_FAV)
                        && !out.contains(s)) {
                    out.add(s);
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    public static boolean addLabel(String name) {
        String n = name == null ? "" : name.trim();
        if (n.length() == 0) return false;
        if (n.equals(TAB_ALL) || n.equals(TAB_FAV)) return false;
        List<String> list = labels();
        if (list.contains(n)) return false;
        list.add(n);
        JSONArray arr = new JSONArray();
        for (String s : list) arr.put(s);
        sp().edit().putString(K_LABELS, arr.toString()).apply();
        return true;
    }

    /** 删除自建标签，同时清除该标签下的漫画归属。 */
    public static void removeLabel(String name) {
        if (name == null || name.length() == 0) return;
        List<String> list = labels();
        if (!list.remove(name)) return;
        JSONArray arr = new JSONArray();
        for (String s : list) arr.put(s);
        sp().edit().putString(K_LABELS, arr.toString()).apply();
        try {
            JSONObject o = items();
            java.util.List<String> keys = new ArrayList<String>();
            java.util.Iterator<String> it = o.keys();
            while (it.hasNext()) keys.add(it.next());
            for (String k : keys) {
                if (name.equals(o.optString(k, ""))) o.remove(k);
            }
            saveItems(o);
        } catch (Throwable ignored) {
        }
    }

    /** 全部标签页：所有 / 收藏 / 自建标签。 */
    public static List<String> tabs() {
        List<String> out = new ArrayList<String>();
        out.add(TAB_ALL);
        out.add(TAB_FAV);
        out.addAll(labels());
        return out;
    }

    public static boolean isFavorite(String key) {
        if (key == null || key.length() == 0) return false;
        try {
            JSONArray arr = new JSONArray(sp().getString(K_FAV, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                if (key.equals(arr.optString(i, ""))) return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static void setFavorite(String key, boolean fav) {
        if (key == null || key.length() == 0) return;
        List<String> list = new ArrayList<String>();
        try {
            JSONArray arr = new JSONArray(sp().getString(K_FAV, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                String s = arr.optString(i, "");
                if (s.length() > 0 && !s.equals(key)) list.add(s);
            }
        } catch (Throwable ignored) {
        }
        if (fav) list.add(key);
        JSONArray arr = new JSONArray();
        for (String s : list) arr.put(s);
        sp().edit().putString(K_FAV, arr.toString()).apply();
    }

    public static boolean toggleFavorite(String key) {
        boolean now = !isFavorite(key);
        setFavorite(key, now);
        return now;
    }

    /** 漫画所在的自定义标签，空字符串表示不在任何标签中。 */
    public static String labelOf(String key) {
        if (key == null || key.length() == 0) return "";
        try {
            return items().optString(key, "");
        } catch (Throwable ignored) {
        }
        return "";
    }

    /** 移入指定标签，传空字符串表示移出标签。 */
    public static void setLabel(String key, String label) {
        if (key == null || key.length() == 0) return;
        try {
            JSONObject o = items();
            if (label == null || label.length() == 0) o.remove(key);
            else o.put(key, label);
            saveItems(o);
        } catch (Throwable ignored) {
        }
    }

    public static String lastTab() {
        String t = sp().getString(K_LAST, TAB_ALL);
        return t == null || t.length() == 0 ? TAB_ALL : t;
    }

    public static void lastTab(String tab) {
        sp().edit().putString(K_LAST, tab == null || tab.length() == 0 ? TAB_ALL : tab).apply();
    }

    private static JSONObject items() {
        try {
            return new JSONObject(sp().getString(K_LABEL_MAP, "{}"));
        } catch (Throwable ignored) {
            return new JSONObject();
        }
    }

    private static void saveItems(JSONObject o) {
        sp().edit().putString(K_LABEL_MAP, o.toString()).apply();
    }
}
