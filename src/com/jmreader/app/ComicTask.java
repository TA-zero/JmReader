package com.jmreader.app;

import org.json.JSONObject;

/** 下载任务。 */
public class ComicTask {
    public static final int ST_QUEUED = 0;
    public static final int ST_RUNNING = 1;
    public static final int ST_PAUSED = 2;
    public static final int ST_DONE = 3;
    public static final int ST_ERROR = 4;

    public String localId = "";
    public String albumId = "";
    public String title = "";
    public String dirName = "";
    public String dirUri = "";
    public String storeKind = Vault.KIND_FILE;
    public String coverName = "cover.jpg";
    public int totalPages = 0;
    public int donePages = 0;
    /** 已保存图片的算法版本；旧版本任务需要重新下载。 */
    public int imgVersion = 3;
    public long bytes = 0;
    public int state = ST_QUEUED;
    public String error = "";
    public boolean autoResume = false;
    public long created = 0;
    public long updated = 0;

    public transient int speed = 0;
    public transient volatile boolean pauseRequested = false;
    public transient volatile boolean stopRequested = false;

    public boolean isDone() {
        return state == ST_DONE;
    }

    public boolean isActive() {
        return state == ST_RUNNING || state == ST_QUEUED;
    }

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("localId", localId);
            o.put("albumId", albumId);
            o.put("title", title);
            o.put("dirName", dirName);
            o.put("dirUri", dirUri);
            o.put("storeKind", storeKind);
            o.put("coverName", coverName);
            o.put("totalPages", totalPages);
            o.put("donePages", donePages);
            o.put("imgVersion", imgVersion);
            o.put("bytes", bytes);
            o.put("state", state);
            o.put("error", error);
            o.put("autoResume", autoResume);
            o.put("created", created);
            o.put("updated", updated);
        } catch (Exception ignored) {
        }
        return o;
    }

    public static ComicTask fromJson(JSONObject o) {
        ComicTask t = new ComicTask();
        t.localId = o.optString("localId", "");
        t.albumId = o.optString("albumId", "");
        t.title = o.optString("title", "");
        t.dirName = o.optString("dirName", "");
        t.dirUri = o.optString("dirUri", "");
        t.storeKind = o.optString("storeKind", Vault.KIND_FILE);
        t.coverName = o.optString("coverName", "cover.jpg");
        t.totalPages = o.optInt("totalPages", 0);
        t.donePages = o.optInt("donePages", 0);
        t.imgVersion = o.optInt("imgVersion", 0);
        t.bytes = o.optLong("bytes", 0);
        t.state = o.optInt("state", ST_QUEUED);
        t.error = o.optString("error", "");
        t.autoResume = o.optBoolean("autoResume", false);
        t.created = o.optLong("created", 0);
        t.updated = o.optLong("updated", 0);
        return t;
    }
}
