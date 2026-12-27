package com.jmreader.app;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** 漫画压缩包：把已下载的图片打包为 packed.zip，阅读时解压到临时目录。 */
public final class PackUtil {
    public static final String ZIP = "packed.zip";
    public static final String INFO = "packed.txt";

    /** 进度回调：percent 取值 0-100。 */
    public interface Progress {
        void onProgress(int percent);
    }

    private PackUtil() {
    }

    public static File tempRoot() {
        File base = Ctx.app().getCacheDir();
        return new File(base, "unpack");
    }

    /** 每本漫画固定的临时解压目录。 */
    public static File tempDirFor(String dirUri) {
        String key = Integer.toHexString(dirUri.hashCode()) + "_"
                + Integer.toHexString(dirUri.length());
        return new File(tempRoot(), key);
    }

    public static boolean isImage(String name) {
        String n = name.toLowerCase();
        return n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png")
                || n.endsWith(".webp") || n.endsWith(".gif");
    }

    public static boolean isPacked(Vault.Dir dir) {
        return dir != null && dir.find(ZIP) != null;
    }

    public static int packedPages(Vault.Dir dir) {
        if (dir == null) return 0;
        Vault.Item info = dir.find(INFO);
        if (info == null) return 0;
        InputStream is = null;
        try {
            is = info.openIn();
            byte[] data = new byte[256];
            int n = is.read(data);
            if (n <= 0) return 0;
            String text = new String(data, 0, n, "UTF-8");
            int idx = text.indexOf("pages=");
            if (idx < 0) return 0;
            int end = idx + 6;
            int e = end;
            while (e < text.length() && Character.isDigit(text.charAt(e))) e++;
            return Integer.parseInt(text.substring(end, e));
        } catch (Throwable t) {
            return 0;
        } finally {
            close(is);
        }
    }

    /**
     * 压缩目录内的图片，成功后删除原图。返回节省的字节数；
     * 已压缩时返回 -1。
     */
    public static long pack(Vault.Dir dir) throws Exception {
        return pack(dir, null);
    }

    public static long pack(Vault.Dir dir, Progress progress) throws Exception {
        if (dir == null) throw new IOException("目录不存在");
        if (dir.find(ZIP) != null) return -1;
        List<Vault.Item> images = new ArrayList<Vault.Item>();
        long original = 0;
        Vault.Item cover = dir.find("cover.jpg");
        for (Vault.Item it : dir.list()) {
            if (it.isDir()) continue;
            String n = it.name();
            if (n.equalsIgnoreCase("cover.jpg")) continue;
            if (!isImage(n)) continue;
            images.add(it);
            original += it.size();
        }
        if (images.isEmpty()) throw new IOException("没有可压缩的图片");

        Vault.Item zipItem = dir.createFile(ZIP, "application/zip");
        long zipSize = 0;
        ZipOutputStream zos = null;
        try {
            OutputStream os = zipItem.openOut();
            zos = new ZipOutputStream(new BufferedOutputStream(os, 64 * 1024));
            zos.setLevel(6);
            byte[] buf = new byte[64 * 1024];
            int finished = 0;
            for (Vault.Item it : images) {
                InputStream is = null;
                try {
                    is = it.openIn();
                    zos.putNextEntry(new ZipEntry(it.name()));
                    int n;
                    while ((n = is.read(buf)) != -1) zos.write(buf, 0, n);
                    zos.closeEntry();
                } finally {
                    close(is);
                }
                finished++;
                if (progress != null) {
                    // 打包占 0-70%，删除原图占 70-100%
                    progress.onProgress(finished * 70 / images.size());
                }
            }
            zos.finish();
        } catch (Throwable t) {
            close(zos);
            zipItem.delete();
            throw t instanceof Exception ? (Exception) t : new IOException(String.valueOf(t));
        } finally {
            close(zos);
        }
        zipSize = zipItem.size();

        // 没有封面时用第一张图补一份，保证列表仍能显示封面
        if (cover == null) {
            InputStream is = null;
            OutputStream os = null;
            try {
                is = images.get(0).openIn();
                os = dir.createFile("cover.jpg", "image/jpeg").openOut();
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = is.read(buf)) != -1) os.write(buf, 0, n);
            } catch (Throwable t) {
                Logs.w("pack", "生成封面失败: " + t.getMessage());
            } finally {
                close(is);
                close(os);
            }
        }

        // 删除原图，只留压缩包与元数据
        int removed = 0;
        for (Vault.Item it : images) {
            if (!it.delete()) Logs.w("pack", "删除原图失败: " + it.name());
            removed++;
            if (progress != null) {
                progress.onProgress(70 + removed * 29 / images.size());
            }
        }

        OutputStream info = null;
        try {
            info = dir.createFile(INFO, "text/plain").openOut();
            info.write(("pages=" + images.size() + "\n").getBytes("UTF-8"));
            info.flush();
        } finally {
            close(info);
        }
        if (progress != null) progress.onProgress(100);
        return Math.max(0, original - zipSize);
    }

    /** 解压 packed.zip 到 dest（先清空），返回图片页数。 */
    public static int unpack(Vault.Item zipItem, File dest) throws Exception {
        return unpack(zipItem, dest, 0, null);
    }

    public static int unpack(Vault.Item zipItem, File dest, int totalPages, Progress progress)
            throws Exception {
        deleteDir(dest);
        if (!dest.exists() && !dest.mkdirs()) throw new IOException("无法创建临时目录");
        int pages = 0;
        ZipInputStream zis = null;
        try {
            zis = new ZipInputStream(zipItem.openIn());
            byte[] buf = new byte[64 * 1024];
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                if (e.isDirectory()) continue;
                String name = e.getName();
                int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
                if (slash >= 0) name = name.substring(slash + 1);
                if (name.length() == 0 || !isImage(name)) continue;
                File out = new File(dest, name);
                OutputStream os = null;
                try {
                    os = new BufferedOutputStream(new FileOutputStream(out), 64 * 1024);
                    int n;
                    while ((n = zis.read(buf)) != -1) os.write(buf, 0, n);
                } finally {
                    close(os);
                }
                pages++;
                if (progress != null && totalPages > 0) {
                    progress.onProgress(Math.min(99, pages * 100 / totalPages));
                }
            }
        } finally {
            close(zis);
        }
        if (pages == 0) throw new IOException("压缩包内没有图片");
        if (progress != null) progress.onProgress(100);
        return pages;
    }

    /** 把 packed.zip 解压还原到目录本身（持久解压），返回图片页数。 */
    public static int expand(Vault.Dir dir, Progress progress) throws Exception {
        if (dir == null) throw new IOException("目录不存在");
        Vault.Item zip = dir.find(ZIP);
        if (zip == null) return 0;
        int total = packedPages(dir);
        int pages = 0;
        ZipInputStream zis = null;
        try {
            zis = new ZipInputStream(zip.openIn());
            byte[] buf = new byte[64 * 1024];
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                if (e.isDirectory()) continue;
                String name = e.getName();
                int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
                if (slash >= 0) name = name.substring(slash + 1);
                if (name.length() == 0 || !isImage(name)) continue;
                String lower = name.toLowerCase();
                String mime = lower.endsWith(".png") ? "image/png"
                        : lower.endsWith(".webp") ? "image/webp"
                        : lower.endsWith(".gif") ? "image/gif" : "image/jpeg";
                OutputStream os = null;
                try {
                    os = new BufferedOutputStream(dir.createFile(name, mime).openOut(), 64 * 1024);
                    int n;
                    while ((n = zis.read(buf)) != -1) os.write(buf, 0, n);
                } finally {
                    close(os);
                }
                pages++;
                if (progress != null && total > 0) {
                    progress.onProgress(Math.min(90, pages * 90 / total));
                }
            }
        } finally {
            close(zis);
        }
        if (pages == 0) throw new IOException("压缩包内没有图片");
        zip.delete();
        Vault.Item info = dir.find(INFO);
        if (info != null) info.delete();
        if (progress != null) progress.onProgress(100);
        return pages;
    }

    /** 清空所有临时解压目录，返回释放字节数。 */
    public static long cleanTempAll() {
        return deleteDir(tempRoot());
    }

    public static long deleteDir(File f) {
        if (f == null || !f.exists()) return 0;
        long total = 0;
        File[] children = f.listFiles();
        if (children != null) {
            for (File c : children) total += deleteDir(c);
        }
        long len = f.isFile() ? f.length() : 0;
        if (f.delete()) total += len;
        return total;
    }

    public static void close(java.io.Closeable c) {
        if (c != null) {
            try {
                c.close();
            } catch (Exception ignored) {
            }
        }
    }
}
