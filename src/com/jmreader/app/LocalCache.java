package com.jmreader.app;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/** 推荐列表与封面的本地缓存：每日 00:00 失效，每周一 00:00 刷新。 */
public final class LocalCache {
    private LocalCache() {
    }

    private static File dir() {
        File d = new File(Ctx.app().getCacheDir(), "rec");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static long dailyExpire() {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.DAY_OF_MONTH, 1);
        return c.getTimeInMillis();
    }

    /** 下周刷新点：下周一 00:00（新的一周开始即失效）。 */
    public static long weeklyExpire() {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        int diff = (Calendar.MONDAY - c.get(Calendar.DAY_OF_WEEK) + 7) % 7;
        if (diff == 0) diff = 7;
        c.add(Calendar.DAY_OF_MONTH, diff);
        return c.getTimeInMillis();
    }

    /** 每日缓存标识：yyyyMMdd，跨天自动失效。 */
    public static String dayStamp() {
        return new java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US)
                .format(new java.util.Date());
    }

    /** 每周缓存标识：以周一 00:00 为界，新的一周自动换 key。 */
    public static String weekStamp() {
        long days = (System.currentTimeMillis() + 3L * 86400000L) / 86400000L;
        return "w" + (days / 7L);
    }

    private static String prefixOf(String key) {
        if (key == null) return "";
        int i = key.indexOf('_');
        return i < 0 ? key : key.substring(0, i + 1);
    }

    private static void clearPrefix(String prefix) {
        clearPrefixExcept(prefix, null);
    }

    private static void clearPrefixExcept(String prefix, String keepName) {
        File[] files = dir().listFiles();
        if (files == null) return;
        for (File f : files) {
            String n = f.getName();
            if (!n.startsWith(prefix)) continue;
            if (keepName != null && n.equals(keepName)) continue;
            delete(f);
        }
    }

    private static boolean launchCleared = false;

    /** 进入软件只清理在线阅读临时缓存；推荐缓存由每日/每周标识控制有效期。 */
    public static void clearOnLaunch() {
        if (launchCleared) return;
        launchCleared = true;
        try {
            delete(onlineDir());
        } catch (Throwable ignored) {
        }
    }

    /** 在线阅读图片的临时缓存目录（退出软件后会被清理）。 */
    public static File onlineDir() {
        File d = new File(Ctx.app().getCacheDir(), "online");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static void saveList(String key, List<JmClient.RecItem> items, long expireAt) {
        FileOutputStream fo = null;
        try {
            // 同前缀的旧周期缓存直接删掉，避免越攒越多
            clearPrefixExcept(prefixOf(key), key + ".json");
            JSONArray arr = new JSONArray();
            for (JmClient.RecItem r : items) {
                JSONObject o = new JSONObject();
                o.put("id", r.id);
                o.put("name", r.name);
                o.put("author", r.author);
                o.put("cover", r.cover);
                arr.put(o);
            }
            JSONObject root = new JSONObject();
            root.put("expire", expireAt);
            root.put("list", arr);
            // 先写临时文件再改名，避免写到一半被杀进程留下损坏缓存
            File target = new File(dir(), key + ".json");
            File tmp = new File(dir(), key + ".json.tmp");
            fo = new FileOutputStream(tmp);
            fo.write(root.toString().getBytes("UTF-8"));
            fo.flush();
            fo.close();
            fo = null;
            if (tmp.renameTo(target)) {
                Logs.w("rec", "推荐缓存已保存: " + key + " (" + items.size() + " 项)");
            } else {
                tmp.delete();
            }
        } catch (Throwable ignored) {
        } finally {
            if (fo != null) try {
                fo.close();
            } catch (Throwable ignored) {
            }
        }
    }

    /** 读取未过期的缓存；过期或不存在返回 null（并清理旧周期缓存）。 */
    public static List<JmClient.RecItem> loadList(String key) {
        try {
            File f = new File(dir(), key + ".json");
            if (!f.exists()) {
                clearPrefix(prefixOf(key));
                return null;
            }
            byte[] data = new byte[(int) f.length()];
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            int n = in.read(data);
            in.close();
            if (n <= 0) return null;
            JSONObject root = new JSONObject(new String(data, 0, n, "UTF-8"));
            if (root.optLong("expire", 0) <= System.currentTimeMillis()) {
                f.delete();
                clearPrefix(prefixOf(key));
                return null;
            }
            JSONArray arr = root.optJSONArray("list");
            if (arr == null) return null;
            List<JmClient.RecItem> out = new ArrayList<JmClient.RecItem>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                JmClient.RecItem r = new JmClient.RecItem();
                r.id = o.optString("id", "");
                r.name = o.optString("name", "");
                r.author = o.optString("author", "");
                r.cover = o.optString("cover", "");
                if (r.id.length() > 0) out.add(r);
            }
            return out.isEmpty() ? null : out;
        } catch (Throwable e) {
            // 缓存文件损坏时删掉，下次直接重新拉取
            try {
                new File(dir(), key + ".json").delete();
            } catch (Throwable ignored) {
            }
            return null;
        }
    }

    private static File coverFile(String url) {
        String name = Integer.toHexString(url.hashCode()) + "-" + Math.abs(url.length()) + ".img";
        return new File(dir(), name);
    }

    /** 封面磁盘缓存：命中直接解码，未命中走网络并写盘。 */
    public static Bitmap cover(String url, int sample) {
        if (url == null || url.length() == 0) return null;
        File f = coverFile(url);
        if (!f.exists()) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inPreferredConfig = Bitmap.Config.RGB_565;
        o.inSampleSize = Math.max(1, sample);
        return BitmapFactory.decodeFile(f.getAbsolutePath(), o);
    }

    public static void saveCover(String url, byte[] data) {
        if (url == null || data == null || data.length == 0) return;
        FileOutputStream fo = null;
        try {
            fo = new FileOutputStream(coverFile(url));
            fo.write(data);
        } catch (Throwable ignored) {
        } finally {
            if (fo != null) try {
                fo.close();
            } catch (Throwable ignored) {
            }
        }
    }

    public static void clearAll() {
        delete(dir());
    }

    private static void delete(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] cs = f.listFiles();
            if (cs != null) for (File c : cs) delete(c);
        }
        f.delete();
    }
}
