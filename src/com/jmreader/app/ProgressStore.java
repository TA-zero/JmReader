package com.jmreader.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;

/** 阅读进度：记录每本漫画（在线按章节）看到第几页、页内偏移与更新时间。 */
public final class ProgressStore {
    private static final String K_MAP = "rp_map";
    /** 最多保留多少条进度，超出后按更新时间淘汰最旧的。 */
    private static final int MAX = 300;

    private ProgressStore() {
    }

    private static SharedPreferences sp() {
        return Ctx.app().getSharedPreferences("jmreader", Context.MODE_PRIVATE);
    }

    public static final class Item {
        public final int page;
        public final int offset;

        Item(int page, int offset) {
            this.page = page;
            this.offset = offset;
        }
    }

    public static Item get(String key) {
        if (key == null || key.length() == 0) return null;
        try {
            JSONObject o = map();
            JSONArray arr = o.optJSONArray(key);
            if (arr == null || arr.length() < 2) return null;
            return new Item(Math.max(0, arr.optInt(0, 0)), Math.max(0, arr.optInt(1, 0)));
        } catch (Throwable ignored) {
        }
        return null;
    }

    public static void save(String key, int page, int offset) {
        if (key == null || key.length() == 0) return;
        try {
            JSONObject o = map();
            JSONArray arr = new JSONArray();
            arr.put(Math.max(0, page));
            arr.put(Math.max(0, offset));
            arr.put(System.currentTimeMillis());
            o.put(key, arr);
            prune(o);
            sp().edit().putString(K_MAP, o.toString()).apply();
        } catch (Throwable ignored) {
        }
    }

    public static void remove(String key) {
        if (key == null || key.length() == 0) return;
        try {
            JSONObject o = map();
            o.remove(key);
            sp().edit().putString(K_MAP, o.toString()).apply();
        } catch (Throwable ignored) {
        }
    }

    /** 已记录的漫画数量。 */
    public static int count() {
        return map().length();
    }

    public static void clearAll() {
        sp().edit().putString(K_MAP, "{}").apply();
    }

    private static JSONObject map() {
        try {
            return new JSONObject(sp().getString(K_MAP, "{}"));
        } catch (Throwable ignored) {
            return new JSONObject();
        }
    }

    private static void prune(JSONObject o) {
        if (o.length() <= MAX) return;
        final JSONObject src = o;
        List<String> keys = new ArrayList<String>();
        Iterator<String> it = src.keys();
        while (it.hasNext()) keys.add(it.next());
        Collections.sort(keys, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                long ta = time(src, a);
                long tb = time(src, b);
                return ta < tb ? -1 : (ta > tb ? 1 : 0);
            }
        });
        for (int i = 0; i < keys.size() - MAX; i++) src.remove(keys.get(i));
    }

    private static long time(JSONObject o, String key) {
        JSONArray arr = o.optJSONArray(key);
        return arr == null ? 0L : arr.optLong(2, 0L);
    }
}
