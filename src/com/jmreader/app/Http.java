package com.jmreader.app;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/** 轻量 HTTP 客户端（自动跟随跳转、Cookie、gzip）。 */
public final class Http {
    public interface Progress {
        void onProgress(long read, long total);
    }

    public static class Resp {
        public final int code;
        public final String url;
        public final byte[] body;
        public final String location;

        Resp(int code, String url, byte[] body, String location) {
            this.code = code;
            this.url = url;
            this.body = body == null ? new byte[0] : body;
            this.location = location == null ? "" : location;
        }

        public String text() {
            try {
                return new String(body, "UTF-8");
            } catch (Exception e) {
                return "";
            }
        }
    }

    private static final Map<String, String> COOKIES =
            Collections.synchronizedMap(new LinkedHashMap<String, String>());

    static {
        try {
            // 允许更多 keep-alive 连接复用，减少重复 TLS 握手
            System.setProperty("http.maxConnections", "32");
            System.setProperty("http.keepAlive", "true");
        } catch (Throwable ignored) {
        }
    }

    private Http() {
    }

    public static Map<String, String> cookies() {
        synchronized (COOKIES) {
            return new HashMap<String, String>(COOKIES);
        }
    }

    public static void clearCookies() {
        COOKIES.clear();
    }

    /** 只测握手/首包延迟，不读取完整响应，用于线路测速。 */
    public static long latency(String url, int timeoutMs) throws IOException {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(timeoutMs);
            c.setReadTimeout(timeoutMs);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 10)");
            c.setRequestProperty("Accept-Encoding", "gzip");
            long start = System.nanoTime();
            c.getResponseCode();
            long ms = (System.nanoTime() - start) / 1000000L;
            return ms <= 0 ? 1 : ms;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    public static Resp get(String url, Map<String, String> headers) throws IOException {
        return req(url, "GET", null, headers, null, false, 12000, 35000);
    }

    public static Resp get(String url, Map<String, String> headers, Progress p) throws IOException {
        return req(url, "GET", null, headers, p, false, 12000, 35000);
    }

    /** 快速请求：解析等对延迟敏感的接口使用，超时更短。 */
    public static Resp getQuick(String url, Map<String, String> headers, int timeoutMs) throws IOException {
        return req(url, "GET", null, headers, null, false, timeoutMs, timeoutMs);
    }

    /** 不自动跟随跳转，用于域名探测。 */
    public static Resp raw(String url, Map<String, String> headers) throws IOException {
        return req(url, "GET", null, headers, null, true, 8000, 15000);
    }

    /** 预热到线路的连接（DNS + TLS），后续请求可直接复用 keep-alive 连接。 */
    public static void warmUp(final String host) {
        if (host == null || host.length() == 0) return;
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                HttpURLConnection c = null;
                try {
                    c = (HttpURLConnection) new URL("https://" + host + "/").openConnection();
                    c.setConnectTimeout(4000);
                    c.setReadTimeout(4000);
                    c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 10)");
                    c.setRequestProperty("Accept-Encoding", "gzip");
                    c.getResponseCode();
                    InputStream is = c.getInputStream();
                    if (is != null) {
                        byte[] buf = new byte[1024];
                        if (is.read(buf) > 0) {
                            // 读取少量数据即可，连接会留在池中复用
                        }
                        is.close();
                    }
                } catch (Throwable ignored) {
                }
            }
        }, "http-warm");
        t.setDaemon(true);
        t.start();
    }

    public static Resp req(String url, String method, byte[] body,
                           Map<String, String> headers, Progress p, boolean noRedirect) throws IOException {
        return req(url, method, body, headers, p, noRedirect, 12000, 35000);
    }

    public static Resp req(String url, String method, byte[] body,
                           Map<String, String> headers, Progress p, boolean noRedirect,
                           int connectMs, int readMs) throws IOException {
        String cur = url;
        String m = method;
        for (int hop = 0; hop < 8; hop++) {
            HttpURLConnection conn = (HttpURLConnection) new URL(cur).openConnection();
            conn.setConnectTimeout(connectMs);
            conn.setReadTimeout(readMs);
            conn.setInstanceFollowRedirects(false);
            conn.setRequestMethod(m);
            conn.setRequestProperty("Accept-Encoding", "gzip");
            if (headers != null) {
                for (Map.Entry<String, String> e : headers.entrySet()) {
                    if (e.getKey() != null && e.getValue() != null) {
                        conn.setRequestProperty(e.getKey(), e.getValue());
                    }
                }
            }
            String cookie = cookieHeader();
            if (cookie.length() > 0 && (headers == null || !headers.containsKey("Cookie"))) {
                conn.setRequestProperty("Cookie", cookie);
            }
            if (body != null) {
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
                conn.setFixedLengthStreamingMode(body.length);
                OutputStream os = conn.getOutputStream();
                os.write(body);
                os.flush();
                os.close();
            }
            int code = conn.getResponseCode();
            collectCookies(conn);
            String loc = conn.getHeaderField("Location");
            if (!noRedirect && (code == 301 || code == 302 || code == 303 || code == 307 || code == 308)
                    && loc != null && loc.length() > 0) {
                conn.disconnect();
                cur = new URL(new URL(cur), loc).toString();
                if (code == 303) m = "GET";
                continue;
            }
            InputStream is = null;
            try {
                is = (code >= 400) ? conn.getErrorStream() : conn.getInputStream();
            } catch (IOException e) {
                is = conn.getErrorStream();
            }
            byte[] data = readAll(is, conn.getHeaderField("Content-Encoding"), p,
                    conn.getContentLength());
            // 读完后交给连接池复用（keep-alive），不再 disconnect，避免每张图都重新 TLS 握手
            return new Resp(code, cur, data, loc);
        }
        throw new IOException("跳转次数过多");
    }

    private static String cookieHeader() {
        StringBuilder sb = new StringBuilder();
        synchronized (COOKIES) {
            for (Map.Entry<String, String> e : COOKIES.entrySet()) {
                if (sb.length() > 0) sb.append("; ");
                sb.append(e.getKey()).append('=').append(e.getValue());
            }
        }
        return sb.toString();
    }

    private static void collectCookies(HttpURLConnection conn) {
        Map<String, List<String>> fields = conn.getHeaderFields();
        if (fields == null) return;
        for (Map.Entry<String, List<String>> e : fields.entrySet()) {
            if (e.getKey() == null || !"set-cookie".equalsIgnoreCase(e.getKey())) continue;
            for (String v : e.getValue()) {
                if (v == null) continue;
                int semi = v.indexOf(';');
                String pair = semi >= 0 ? v.substring(0, semi) : v;
                int eq = pair.indexOf('=');
                if (eq <= 0) continue;
                String name = pair.substring(0, eq).trim();
                String val = pair.substring(eq + 1).trim();
                if (name.length() == 0) continue;
                if (val.length() == 0 || val.equalsIgnoreCase("deleted")) {
                    COOKIES.remove(name);
                } else {
                    COOKIES.put(name, val);
                }
            }
        }
    }

    private static byte[] readAll(InputStream raw, String encoding, Progress p, int total)
            throws IOException {
        if (raw == null) return new byte[0];
        InputStream in = raw;
        if (encoding != null && encoding.toLowerCase().contains("gzip")) {
            in = new GZIPInputStream(raw);
        }
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        long count = 0;
        int n;
        while ((n = in.read(buf)) != -1) {
            bos.write(buf, 0, n);
            count += n;
            if (p != null) p.onProgress(count, total > 0 ? total : -1);
        }
        try {
            in.close();
        } catch (Exception ignored) {
        }
        return bos.toByteArray();
    }
}
