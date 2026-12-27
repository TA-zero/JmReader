package com.jmreader.app;

import java.io.UnsupportedEncodingException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** 与解析、图片分块相关的通用逻辑。 */
public final class JmUtil {
    public static final int SCRAMBLE_220980 = 220980;
    public static final int SCRAMBLE_268850 = 268850;
    public static final int SCRAMBLE_421926 = 421926;

    private JmUtil() {
    }

    public static List<String> extractIds(String input) {
        LinkedHashSet<String> out = new LinkedHashSet<String>();
        if (input == null) return new ArrayList<String>();
        String[] parts = input.split("[,，、;；\\s\\n\\r]+");
        for (String part : parts) {
            StringBuilder digits = new StringBuilder();
            for (int i = 0; i < part.length(); i++) {
                char c = part.charAt(i);
                if (c >= '0' && c <= '9') digits.append(c);
            }
            String v = digits.toString();
            if (v.length() > 0) out.add(v);
        }
        return new ArrayList<String>(out);
    }

    public static int scrambleNum(String scrambleId, String aid, String fileName) {
        long sid = parseLong(scrambleId, 0);
        long a = parseLong(aid, 0);
        if (sid <= 0) return 0;
        if (a < sid) return 0;
        if (a < SCRAMBLE_268850) return 10;
        int x = a < SCRAMBLE_421926 ? 10 : 8;
        // 官方算法只使用不带扩展名的图片名（例如 00001），带后缀会算出错误的分块数
        String baseName = fileName == null ? "" : fileName;
        int dot = baseName.lastIndexOf('.');
        if (dot > 0) baseName = baseName.substring(0, dot);
        String md5;
        try {
            md5 = NativeCodec.md5Hex((a + baseName).getBytes("UTF-8"));
        } catch (UnsupportedEncodingException e) {
            md5 = NativeCodec.md5Hex((a + baseName).getBytes());
        }
        if (md5 == null || md5.length() < 32) return 0;
        int last = md5.charAt(31);
        int num = (last % x) * 2 + 2;
        return num;
    }

    public static long parseLong(String s, long def) {
        try {
            return Long.parseLong(s.trim());
        } catch (Exception e) {
            return def;
        }
    }

    public static String safeName(String name) {
        if (name == null || name.trim().length() == 0) return "comic";
        String s = name.trim();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '/' || c == '\\' || c == ':' || c == '*' || c == '?'
                    || c == '"' || c == '<' || c == '>' || c == '|' || c < 0x20) {
                sb.append('_');
            } else {
                sb.append(c);
            }
        }
        String out = sb.toString().trim();
        while (out.endsWith(".")) out = out.substring(0, out.length() - 1);
        if (out.length() > 80) out = out.substring(0, 80);
        if (out.length() == 0) out = "comic";
        return out;
    }

    public static String unescape(String s) {
        if (s == null) return "";
        return s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ");
    }

    public static String stripTags(String s) {
        if (s == null) return "";
        return unescape(s.replaceAll("<[^>]+>", "")).trim();
    }

    public static String join(List<String> list, String sep) {
        if (list == null) return "";
        StringBuilder sb = new StringBuilder();
        for (String s : list) {
            if (sb.length() > 0) sb.append(sep);
            sb.append(s);
        }
        return sb.toString();
    }
}
