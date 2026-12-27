package com.jmreader.app;

import android.content.Context;
import android.net.Uri;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

/** 存储抽象：系统目录授权（SAF）或应用专属目录。 */
public abstract class Vault {
    public interface Item {
        String name();

        String uri();

        InputStream openIn() throws IOException;

        OutputStream openOut() throws IOException;

        long size();

        boolean isDir();

        boolean delete();
    }

    public interface Dir {
        String name();

        String uri();

        Dir childDir(String name, boolean create) throws IOException;

        Item createFile(String name, String mime) throws IOException;

        Item find(String name);

        List<Item> list();

        boolean delete();
    }

    public static final String KIND_SAF = "saf";
    public static final String KIND_FILE = "file";

    public abstract String kind();

    public abstract Dir root() throws IOException;

    public static Vault current() {
        String tree = Cfg.tree();
        if (tree.length() > 0) {
            try {
                return new SafVault(Ctx.app(), Uri.parse(tree), true);
            } catch (Throwable t) {
                Logs.w("vault", "目录授权无效: " + t.getMessage());
            }
        }
        return new FileVault(Ctx.app());
    }

    public static Dir openDir(String kind, String uri) throws IOException {
        Context c = Ctx.app();
        if (KIND_SAF.equals(kind)) {
            return new SafVault(c, Uri.parse(uri), false).root();
        }
        return new FileVault(c).dirFromUri(uri);
    }

    public static String rootLabel() {
        String tree = Cfg.tree();
        if (tree.length() == 0) return "应用专属目录";
        try {
            Uri u = Uri.parse(tree);
            String id = android.provider.DocumentsContract.getTreeDocumentId(u);
            if (id != null && id.contains(":")) {
                String path = id.substring(id.indexOf(':') + 1);
                if (path.trim().length() > 0) return "内部存储/" + path;
            }
            return "已选择目录";
        } catch (Throwable t) {
            return "已选择目录";
        }
    }
}
