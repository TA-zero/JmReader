package com.jmreader.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.LinkedHashMap;

/** 版本检测：GitHub Releases（TA-zero/JmReader）。 */
public final class UpdateManager {
    private static final String API =
            "https://api.github.com/repos/TA-zero/JmReader/releases/latest";

    /** 一次发布信息。 */
    public static class Release {
        public String version = "";
        public String notes = "";
        public String apkUrl = "";
        public String pageUrl = "";
    }

    private UpdateManager() {
    }

    public static String currentVersion(Context c) {
        try {
            PackageInfo info = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return info.versionName == null ? "" : info.versionName;
        } catch (Throwable t) {
            return "";
        }
    }

    public static String today() {
        return new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
    }

    /** 拉取最新 Release；没有可用 APK 时也返回版本信息（apkUrl 为空）。 */
    public static Release fetchLatest() throws Exception {
        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("Accept", "application/vnd.github+json");
        headers.put("user-agent", "JmReader-Updater");
        Http.Resp resp = Http.get(API, headers);
        if (resp.code != 200) {
            throw new java.io.IOException("检查更新失败（HTTP " + resp.code + "）");
        }
        JSONObject o = new JSONObject(resp.text());
        Release r = new Release();
        r.version = trimVersion(o.optString("tag_name", ""));
        if (r.version.length() == 0) r.version = trimVersion(o.optString("name", ""));
        r.notes = o.optString("body", "");
        r.pageUrl = o.optString("html_url", "https://github.com/TA-zero/JmReader/releases/");
        JSONArray assets = o.optJSONArray("assets");
        if (assets != null) {
            for (int i = 0; i < assets.length(); i++) {
                JSONObject a = assets.optJSONObject(i);
                if (a == null) continue;
                String name = a.optString("name", "").toLowerCase(Locale.US);
                String url = a.optString("browser_download_url", "");
                if (url.length() == 0) continue;
                if (name.endsWith(".apk")) {
                    r.apkUrl = url;
                    break;
                }
                if (r.apkUrl.length() == 0) r.apkUrl = url;
            }
        }
        if (r.version.length() == 0) throw new java.io.IOException("未获取到版本号");
        return r;
    }

    private static String trimVersion(String v) {
        if (v == null) return "";
        String s = v.trim();
        if (s.startsWith("v") || s.startsWith("V")) s = s.substring(1);
        int i = 0;
        while (i < s.length() && (Character.isDigit(s.charAt(i)) || s.charAt(i) == '.')) i++;
        return s.substring(0, i);
    }

    /** 比较版本号：返回 true 表示 latest 比 current 新。 */
    public static boolean isNewer(String latest, String current) {
        int[] a = parse(latest);
        int[] b = parse(current);
        int n = Math.max(a.length, b.length);
        for (int i = 0; i < n; i++) {
            int x = i < a.length ? a[i] : 0;
            int y = i < b.length ? b[i] : 0;
            if (x > y) return true;
            if (x < y) return false;
        }
        return false;
    }

    private static int[] parse(String v) {
        if (v == null || v.length() == 0) return new int[]{0};
        String[] parts = v.split("\\.");
        int[] out = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            try {
                out[i] = Integer.parseInt(parts[i].replaceAll("[^0-9]", ""));
            } catch (Throwable t) {
                out[i] = 0;
            }
        }
        return out;
    }

    public static File apkFile(Context c) {
        return ApkProvider.apkFile(c);
    }

    /** 进入软件时清理上次下载的安装包（安装完成后自动删除）。 */
    public static void deleteOldApk(Context c) {
        try {
            File f = apkFile(c);
            if (f != null && f.exists()) f.delete();
        } catch (Throwable ignored) {
        }
    }

    /** 请求系统安装。 */
    public static void install(Activity a, File apk) {
        try {
            if (apk == null || !apk.exists()) {
                Toast.makeText(a, "安装包不存在", Toast.LENGTH_SHORT).show();
                return;
            }
            Uri uri = Uri.parse("content://" + ApkProvider.AUTHORITY + "/" + ApkProvider.NAME);
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            a.startActivity(i);
        } catch (Throwable t) {
            Toast.makeText(a, "无法启动安装器：" + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
}
