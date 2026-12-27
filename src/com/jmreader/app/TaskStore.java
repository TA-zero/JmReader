package com.jmreader.app;

import org.json.JSONArray;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/** 任务列表持久化：同步写入私有文件，进程被杀也不丢任务。 */
public final class TaskStore {
    private static final String FILE = "tasks.json";

    private TaskStore() {
    }

    public static List<ComicTask> load() {
        List<ComicTask> out = new ArrayList<ComicTask>();
        String text = null;
        try {
            File f = new File(Ctx.app().getFilesDir(), FILE);
            if (f.exists()) {
                FileInputStream in = new FileInputStream(f);
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
                in.close();
                text = new String(bos.toByteArray(), "UTF-8");
            }
        } catch (Exception e) {
            Logs.w("store", "读取任务文件失败: " + e.getMessage());
        }
        if (text == null || text.trim().length() == 0) text = Cfg.tasksJson();
        try {
            JSONArray arr = new JSONArray(text);
            for (int i = 0; i < arr.length(); i++) {
                ComicTask t = ComicTask.fromJson(arr.optJSONObject(i));
                if (t.localId.length() > 0) out.add(t);
            }
        } catch (Exception e) {
            Logs.w("store", "任务列表解析失败: " + e.getMessage());
        }
        return out;
    }

    public static void save(List<ComicTask> tasks) {
        JSONArray arr = new JSONArray();
        synchronized (tasks) {
            for (ComicTask t : tasks) arr.put(t.toJson());
        }
        String text = arr.toString();
        Cfg.tasksJson(text);
        File dir = Ctx.app().getFilesDir();
        File tmp = new File(dir, FILE + ".tmp");
        File dst = new File(dir, FILE);
        FileOutputStream out = null;
        try {
            out = new FileOutputStream(tmp);
            out.write(text.getBytes("UTF-8"));
            out.flush();
            out.getFD().sync();
            out.close();
            out = null;
            if (!tmp.renameTo(dst)) {
                if (dst.exists()) dst.delete();
                tmp.renameTo(dst);
            }
        } catch (Exception e) {
            Logs.w("store", "写入任务文件失败: " + e.getMessage());
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (Exception ignored) {
                }
            }
        }
    }
}
