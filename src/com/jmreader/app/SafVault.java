package com.jmreader.app;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/** 基于系统目录授权的存储实现。 */
public class SafVault extends Vault {
    private final Context context;
    private final Uri rootUri;

    public SafVault(Context c, Uri uri, boolean isTree) {
        this.context = c;
        if (isTree) {
            String docId = DocumentsContract.getTreeDocumentId(uri);
            this.rootUri = DocumentsContract.buildDocumentUriUsingTree(uri, docId);
        } else {
            this.rootUri = uri;
        }
    }

    @Override
    public String kind() {
        return KIND_SAF;
    }

    @Override
    public Dir root() {
        return new SafDir(rootUri);
    }

    private class SafDir implements Dir {
        private final Uri uri;
        private final String docId;
        private final java.util.LinkedHashMap<String, Item> items =
                new java.util.LinkedHashMap<String, Item>();
        private boolean namesLoaded = false;

        SafDir(Uri uri) {
            this.uri = uri;
            this.docId = DocumentsContract.getDocumentId(uri);
        }

        private synchronized void ensureNames() {
            if (namesLoaded) return;
            namesLoaded = true;
            Cursor cursor = null;
            try {
                Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(uri, docId);
                ContentResolver cr = context.getContentResolver();
                cursor = cr.query(children, new String[]{
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_SIZE,
                        DocumentsContract.Document.COLUMN_MIME_TYPE
                }, null, null, null);
                if (cursor != null) {
                    while (cursor.moveToNext()) {
                        String id = cursor.getString(0);
                        String name = cursor.getString(1);
                        long size = cursor.getLong(2);
                        String mime = cursor.getString(3);
                        boolean dir = DocumentsContract.Document.MIME_TYPE_DIR.equals(mime);
                        Uri child = DocumentsContract.buildDocumentUriUsingTree(uri, id);
                        items.put(name, new SafItem(child, name, size, dir));
                    }
                }
            } catch (Throwable t) {
                namesLoaded = false;
                Logs.w("vault", "读取目录失败: " + t.getMessage());
            } finally {
                if (cursor != null) cursor.close();
            }
        }

        @Override
        public String name() {
            String n = displayName(uri);
            return n == null ? "" : n;
        }

        @Override
        public String uri() {
            return uri.toString();
        }

        @Override
        public Dir childDir(String name, boolean create) throws IOException {
            Item found = find(name);
            if (found != null) {
                return new SafDir(Uri.parse(found.uri()));
            }
            if (!create) return null;
            try {
                Uri child = DocumentsContract.createDocument(context.getContentResolver(), uri,
                        DocumentsContract.Document.MIME_TYPE_DIR, name);
                if (child == null) throw new IOException("无法创建目录");
                return new SafDir(child);
            } catch (IOException e) {
                throw e;
            } catch (Exception e) {
                throw new IOException("无法创建目录: " + e.getMessage());
            }
        }

        @Override
        public synchronized Item createFile(String name, String mime) throws IOException {
            ensureNames();
            Item existing = items.get(name);
            if (existing != null) return existing;
            try {
                Uri child = DocumentsContract.createDocument(context.getContentResolver(), uri,
                        mime, name);
                if (child == null) throw new IOException("无法创建文件");
                Item item = new SafItem(child, name);
                items.put(name, item);
                return item;
            } catch (IOException e) {
                throw e;
            } catch (Exception e) {
                throw new IOException("无法创建文件: " + e.getMessage());
            }
        }

        @Override
        public synchronized Item find(String name) {
            ensureNames();
            return items.get(name);
        }

        @Override
        public synchronized List<Item> list() {
            ensureNames();
            return new ArrayList<Item>(items.values());
        }

        @Override
        public boolean delete() {
            try {
                return DocumentsContract.deleteDocument(context.getContentResolver(), uri);
            } catch (Exception e) {
                Logs.w("vault", "删除目录失败: " + e.getMessage());
                return false;
            }
        }
    }

    private class SafItem implements Item {
        private final Uri uri;
        private final String name;
        private long knownSize = -1;
        private boolean directory = false;

        SafItem(Uri uri, String name) {
            this(uri, name, -1);
        }

        SafItem(Uri uri, String name, long size) {
            this.uri = uri;
            this.name = name;
            this.knownSize = size;
        }

        SafItem(Uri uri, String name, long size, boolean dir) {
            this(uri, name, size);
            this.directory = dir;
        }

        @Override
        public String name() {
            return name == null ? displayName(uri) : name;
        }

        @Override
        public String uri() {
            return uri.toString();
        }

        @Override
        public InputStream openIn() throws IOException {
            InputStream is = context.getContentResolver().openInputStream(uri);
            if (is == null) throw new IOException("无法读取文件");
            return is;
        }

        @Override
        public OutputStream openOut() throws IOException {
            OutputStream os = context.getContentResolver().openOutputStream(uri, "wt");
            if (os == null) throw new IOException("无法写入文件");
            return os;
        }

        @Override
        public long size() {
            if (knownSize >= 0) return knownSize;
            Cursor c = null;
            try {
                c = context.getContentResolver().query(uri,
                        new String[]{DocumentsContract.Document.COLUMN_SIZE}, null, null, null);
                if (c != null && c.moveToFirst()) knownSize = c.getLong(0);
            } catch (Exception ignored) {
            } finally {
                if (c != null) c.close();
            }
            return knownSize < 0 ? 0 : knownSize;
        }

        @Override
        public boolean isDir() {
            return directory;
        }

        @Override
        public boolean delete() {
            try {
                return DocumentsContract.deleteDocument(context.getContentResolver(), uri);
            } catch (Exception e) {
                Logs.w("vault", "删除文件失败: " + e.getMessage());
                return false;
            }
        }
    }

    private String displayName(Uri uri) {
        Cursor c = null;
        try {
            c = context.getContentResolver().query(uri,
                    new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null);
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }
        return "";
    }
}
