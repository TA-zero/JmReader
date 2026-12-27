package com.jmreader.app;

import android.content.Context;
import android.net.Uri;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/** 应用专属目录存储实现（未授权系统目录时使用）。 */
public class FileVault extends Vault {
    private final File rootDir;

    public FileVault(Context c) {
        File base = c.getExternalFilesDir(null);
        if (base == null) base = c.getFilesDir();
        rootDir = new File(base, "JMComic");
        if (!rootDir.exists()) rootDir.mkdirs();
    }

    @Override
    public String kind() {
        return KIND_FILE;
    }

    @Override
    public Dir root() {
        return new FileDir(rootDir);
    }

    public Dir dirFromUri(String uri) {
        File f;
        if (uri.startsWith("file://")) {
            f = new File(Uri.parse(uri).getPath());
        } else {
            f = new File(uri);
        }
        return new FileDir(f);
    }

    private class FileDir implements Dir {
        private final File dir;

        FileDir(File dir) {
            this.dir = dir;
        }

        @Override
        public String name() {
            return dir.getName();
        }

        @Override
        public String uri() {
            return Uri.fromFile(dir).toString();
        }

        @Override
        public Dir childDir(String name, boolean create) {
            File f = new File(dir, name);
            if (!f.exists()) {
                if (!create) return null;
                f.mkdirs();
            }
            return new FileDir(f);
        }

        @Override
        public Item createFile(String name, String mime) throws IOException {
            if (!dir.exists() && !dir.mkdirs()) throw new IOException("无法创建目录");
            return new FileItem(new File(dir, name));
        }

        @Override
        public Item find(String name) {
            File f = new File(dir, name);
            return f.exists() ? new FileItem(f) : null;
        }

        @Override
        public List<Item> list() {
            List<Item> out = new ArrayList<Item>();
            File[] files = dir.listFiles();
            if (files != null) {
                for (File f : files) {
                    out.add(new FileItem(f));
                }
            }
            return out;
        }

        @Override
        public boolean delete() {
            return deleteRecursive(dir);
        }
    }

    private static boolean deleteRecursive(File f) {
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) {
                for (File c : children) deleteRecursive(c);
            }
        }
        return f.delete();
    }

    private class FileItem implements Item {
        private final File file;

        FileItem(File f) {
            this.file = f;
        }

        @Override
        public String name() {
            return file.getName();
        }

        @Override
        public String uri() {
            return Uri.fromFile(file).toString();
        }

        @Override
        public InputStream openIn() throws IOException {
            return new FileInputStream(file);
        }

        @Override
        public OutputStream openOut() throws IOException {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            return new FileOutputStream(file);
        }

        @Override
        public long size() {
            return file.length();
        }

        @Override
        public boolean isDir() {
            return file.isDirectory();
        }

        @Override
        public boolean delete() {
            return file.delete();
        }
    }
}
