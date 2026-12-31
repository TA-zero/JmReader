package com.jmreader.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 解析客户端：优先接口数据，失败时回退网页解析。 */
public final class JmClient {
    private static final String APP_VERSION_DEFAULT = "2.1.15";
    private static final String SECRET = "185Hcomic3PAPP7R";
    private static final String SECRET_2 = "18comicAPPContent";
    private static final String DOMAIN_SECRET = "diosfjckwpqpdfjkvnqQjsik";
    private static final String UA = "Mozilla/5.0 (Linux; Android 9; V1938CT Build/PQ3A.190705.11211812; wv) "
            + "AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/91.0.4472.114 Safari/537.36";

    private static JmClient instance;

    private final List<String> apiDomains = new CopyOnWriteArrayList<String>();
    private final List<String> imgDomains = new CopyOnWriteArrayList<String>();
    private volatile boolean inited = false;
    private String appVersion = APP_VERSION_DEFAULT;
    private String htmlDomain;
    private volatile int apiPrefer = 0;
    private final Map<String, Long> apiSpeed = new ConcurrentHashMap<String, Long>();
    private final Map<String, Long> imgSpeed = new ConcurrentHashMap<String, Long>();
    private final AtomicInteger imageSeq = new AtomicInteger(0);
    private volatile boolean speedRunning = false;
    /** 最近一次确认可用的时间，用于避免重复多域名竞速。 */
    private volatile long lastGoodAt = 0;
    /** 最近一次测速时间，避免启动阶段反复测速拖慢首次解析。 */
    private volatile long lastSpeedAt = 0;
    /** 最近一次竞速胜出的解析域名。 */
    private volatile String bestDomain = "";
    /** 后台初始化线程，解析首次失败时可等待它拿到最新域名。 */
    private volatile Thread initThread = null;
    /** 解析用的并发短任务池（多域名竞速）。 */
    private final ExecutorService hedgePool = Executors.newCachedThreadPool();
    /** 详情缓存，避免同一本子重复请求。 */
    private final Map<String, CachedJson> detailCache = new ConcurrentHashMap<String, CachedJson>();
    /** album 内所有章节共用同一个 scramble_id，按 album/photo id 缓存。 */
    private final Map<String, String> scrambleCache = new ConcurrentHashMap<String, String>();

    private static final long DETAIL_CACHE_MS = 10 * 60 * 1000L;

    private static class CachedJson {
        final String json;
        final long time;

        CachedJson(String json) {
            this.json = json;
            this.time = System.currentTimeMillis();
        }

        boolean alive() {
            return System.currentTimeMillis() - time < DETAIL_CACHE_MS;
        }
    }

    private JmClient() {
        addAll(apiDomains, new String[]{
                "www.cdnutc.cc", "www.cdnutc.vip", "www.cdnutc.fun", "www.cdnutc.club",
                "www.cdnutc.me", "www.cdnutc.top", "www.cdngwc.net", "www.cdngwc.club",
                "www.cdnutc1.cc", "www.cdnutc2.cc", "www.cdnutc3.cc"
        });
        addAll(imgDomains, new String[]{
                "cdn-msp.jmdanjonproxy.vip", "cdn-msp2.jmdanjonproxy.vip",
                "cdn-msp.jmdanjonproxy.xyz", "cdn-msp12.jmdanjonproxy.xyz",
                "cdn-msp.jmdanjonproxy.top", "cdn-msp2.jmdanjonproxy.top",
                "cdn-msp.jmapiproxy3.cc", "cdn-msp2.jmapiproxy3.cc",
                "cdn-msp.jmapiproxy1.cc", "cdn-msp.jmapiproxy2.cc"
        });
    }

    public static synchronized JmClient get() {
        if (instance == null) instance = new JmClient();
        return instance;
    }

    private static void addAll(List<String> target, String[] values) {
        for (String v : values) target.add(v);
    }

    // ==================== 公共接口 ====================

    public Album getAlbum(String rawId) throws Exception {
        final String id = digits(rawId);
        if (id.length() == 0) throw new IOException("本子码无效");
        ensureInit();
        Exception apiError = null;
        try {
            return albumFromApi(id, 0, null);
        } catch (Exception e) {
            apiError = e;
            Logs.w("jm", "接口获取漫画失败: " + e.getMessage());
        }
        // 首次解析可能碰上域名更新还没跑完，等它拿到最新域名后再试一次
        if (awaitInit()) {
            try {
                return albumFromApi(id, 0, null);
            } catch (Exception e) {
                apiError = e;
                Logs.w("jm", "接口获取漫画重试失败: " + e.getMessage());
            }
        }
        try {
            return albumFromHtml(id);
        } catch (Exception e) {
            Logs.w("jm", "网页获取漫画失败: " + e.getMessage());
            throw new IOException(friendly(apiError != null ? apiError : e));
        }
    }

    public Chapter getChapter(String rawId) throws Exception {
        final String id = digits(rawId);
        ensureInit();
        Exception apiError = null;
        try {
            return chapterFromApi(id);
        } catch (Exception e) {
            apiError = e;
            Logs.w("jm", "接口获取章节失败: " + e.getMessage());
        }
        if (awaitInit()) {
            try {
                return chapterFromApi(id);
            } catch (Exception e) {
                apiError = e;
                Logs.w("jm", "接口获取章节重试失败: " + e.getMessage());
            }
        }
        try {
            return chapterFromHtml(id);
        } catch (Exception e) {
            throw new IOException(friendly(apiError != null ? apiError : e));
        }
    }

    /** 初始化还在跑时最多等 2 秒；返回 true 表示域名表可能已更新，值得再试一次。 */
    private boolean awaitInit() {
        Thread t = initThread;
        if (t == null || !t.isAlive()) return false;
        try {
            t.join(2000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
        return true;
    }

    public byte[] image(Chapter chapter, String fileName, Http.Progress p) throws Exception {
        LinkedHashSet<String> domains = new LinkedHashSet<String>();
        String preferred = imageDomainFor(imageSeq.getAndIncrement());
        if (preferred.length() > 0) domains.add(preferred);
        if (chapter.imageDomain != null && chapter.imageDomain.length() > 0) {
            domains.add(chapter.imageDomain);
        }
        domains.addAll(imgDomains);
        Exception last = null;
        for (String d : domains) {
            String url = "https://" + d + "/media/photos/" + chapter.id + "/" + fileName;
            try {
                Http.Resp r = Http.get(url, imageHeaders(apiDomains.isEmpty() ? d : apiDomains.get(0)), p);
                if (r.code == 200 && r.body.length > 256) return r.body;
                last = new IOException("HTTP " + r.code);
            } catch (Exception e) {
                last = e;
            }
        }
        throw last != null ? last : new IOException("图片下载失败");
    }

    /**
     * 封面图：直接用规范封面地址（小图、不需要分块还原、不用先取章节），
     * 比拉取首图再解码快一个数量级，解析与详细页都走这里。
     */
    public byte[] cover(String albumId) throws Exception {
        final String id = digits(albumId);
        if (id.length() == 0) throw new IOException("本子码无效");
        LinkedHashSet<String> domains = new LinkedHashSet<String>();
        int fast = Math.min(3, Math.max(1, imgDomains.size()));
        for (int i = 0; i < fast; i++) {
            String d = imageDomainFor(i);
            if (d.length() > 0) domains.add(d);
        }
        domains.addAll(imgDomains);
        Exception last = null;
        int tries = 0;
        for (String d : domains) {
            if (d == null || d.length() == 0) continue;
            if (tries++ >= 4) break;
            String url = "https://" + d + "/media/albums/" + id + "_3x4.jpg";
            try {
                Http.Resp r = Http.getQuick(url,
                        imageHeaders(apiDomains.isEmpty() ? d : apiDomains.get(0)), 6000);
                if (r.code == 200 && r.body.length > 512) return r.body;
                last = new IOException("HTTP " + r.code);
            } catch (Exception e) {
                last = e;
            }
        }
        throw last != null ? last : new IOException("封面下载失败");
    }

    public String friendly(Throwable e) {
        String msg = e == null ? "" : e.getMessage();
        if (msg == null) msg = "";
        if (msg.contains("Unable to resolve host") || msg.contains("UnknownHost")) {
            return "网络不可用或域名无法访问";
        }
        if (msg.contains("timed out") || msg.contains("timeout")) return "网络连接超时";
        if (msg.length() > 120) msg = msg.substring(0, 120);
        if (msg.length() == 0) return "请求失败，请稍后重试";
        return msg;
    }


    /** 推荐条目（每日/每周共用）。 */
    public static class RecItem {
        public String id = "";
        public String name = "";
        public String author = "";
        public String cover = "";
    }

    private volatile String weekCategoryId = "";
    private volatile String weekTypeId = "";

    /** 封面地址：相对路径拼图片域名，缺失时用规范封面地址。 */
    public String coverUrl(String id, String image) {
        String src = image == null ? "" : image.trim();
        if (src.startsWith("http://") || src.startsWith("https://")) return src;
        if (src.startsWith("//")) return "https:" + src;
        if (imgDomains.isEmpty()) return "";
        String host = "https://" + imgDomains.get(0);
        if (src.length() > 0) return src.startsWith("/") ? host + src : host + "/" + src;
        return host + "/media/albums/" + id + "_3x4.jpg";
    }

    /** 每日推荐：首页推广位，按天更新。 */
    public java.util.List<RecItem> dailyRecommend() throws Exception {
        String json = apiJson("/promote", null);
        java.util.List<RecItem> out = new java.util.ArrayList<RecItem>();
        String t = json == null ? "" : json.trim();
        if (t.startsWith("{")) {
            JSONArray arr = new JSONObject(t).optJSONArray("data");
            if (arr != null) t = arr.toString();
        }
        if (!t.startsWith("[")) return out;
        JSONArray groups = new JSONArray(t);
        for (int i = 0; i < groups.length(); i++) {
            JSONObject g = groups.optJSONObject(i);
            if (g == null) continue;
            JSONArray content = g.optJSONArray("content");
            if (content == null) continue;
            for (int j = 0; j < content.length(); j++) {
                RecItem r = toRec(content.optJSONObject(j));
                if (r != null) out.add(r);
                if (out.size() >= 60) return out;
            }
        }
        return out;
    }

    /** 推荐漫画：首页推广分组（C108 / 推薦本本），优先取本本类分组。 */
    public java.util.List<RecItem> promoteBooks() throws Exception {
        String json = apiJson("/promote", null);
        String t = json == null ? "" : json.trim();
        if (t.startsWith("{")) {
            JSONArray arr = new JSONObject(t).optJSONArray("data");
            if (arr != null) t = arr.toString();
        }
        java.util.List<RecItem> matched = new java.util.ArrayList<RecItem>();
        java.util.List<RecItem> all = new java.util.ArrayList<RecItem>();
        if (!t.startsWith("[")) return all;
        JSONArray groups = new JSONArray(t);
        java.util.Set<String> seenMatched = new java.util.LinkedHashSet<String>();
        java.util.Set<String> seenAll = new java.util.LinkedHashSet<String>();
        for (int i = 0; i < groups.length(); i++) {
            JSONObject g = groups.optJSONObject(i);
            if (g == null) continue;
            String title = g.optString("title", "") + " " + g.optString("slug", "");
            boolean hit = title.toLowerCase().contains("c108")
                    || title.contains("本本") || title.contains("推薦") || title.contains("推荐");
            JSONArray content = g.optJSONArray("content");
            if (content == null) continue;
            for (int j = 0; j < content.length(); j++) {
                RecItem r = toRec(content.optJSONObject(j));
                if (r == null) continue;
                if (seenAll.add(r.id)) all.add(r);
                if (hit && seenMatched.add(r.id)) matched.add(r);
            }
        }
        return matched.isEmpty() ? all : matched;
    }

    /** 每周推荐：/week 取分类与类型，再分页拉取列表。 */
    public java.util.List<RecItem> weeklyRecommend(int page) throws Exception {
        if (weekCategoryId.length() == 0 || weekTypeId.length() == 0) refreshWeekFilter();
        if (weekCategoryId.length() == 0 || weekTypeId.length() == 0) {
            throw new java.io.IOException("未获取到每周推荐分类");
        }
        Map<String, String> p = new LinkedHashMap<String, String>();
        p.put("page", String.valueOf(page));
        p.put("id", weekCategoryId);
        p.put("type", weekTypeId);
        String json = apiJson("/week/filter", p);
        java.util.List<RecItem> out = new java.util.ArrayList<RecItem>();
        JSONArray list = new JSONObject(json).optJSONArray("list");
        if (list != null) {
            for (int i = 0; i < list.length(); i++) {
                RecItem r = toRec(list.optJSONObject(i));
                if (r != null) out.add(r);
            }
        }
        return out;
    }

    private void refreshWeekFilter() throws Exception {
        String json = apiJson("/week", null);
        JSONObject o = new JSONObject(json);
        JSONArray cats = o.optJSONArray("categories");
        JSONArray types = o.optJSONArray("type");
        if (cats != null && cats.length() > 0) {
            JSONObject c = cats.optJSONObject(0);
            if (c != null) weekCategoryId = c.optString("id", "");
        }
        if (types != null && types.length() > 0) {
            JSONObject ty = types.optJSONObject(0);
            if (ty != null) weekTypeId = ty.optString("id", "");
        }
    }

    private RecItem toRec(JSONObject it) {
        if (it == null) return null;
        RecItem r = new RecItem();
        r.id = it.optString("id", "");
        if (r.id.length() == 0) return null;
        r.name = it.optString("name", "");
        r.author = it.optString("author", "");
        r.cover = coverUrl(r.id, it.optString("image", ""));
        return r;
    }

    public String imageUrl(Chapter chapter, String fileName) {
        String d = chapter.imageDomain != null && chapter.imageDomain.length() > 0
                ? chapter.imageDomain : imageDomainFor(0);
        return "https://" + d + "/media/photos/" + chapter.id + "/" + fileName;
    }

    // ==================== 初始化与域名 ====================

    /**
     * 初始化不阻塞解析：/album 直接用内置域名立刻发出，
     * 域名表刷新与 /setting 版本号在后台补齐。
     */
    private void ensureInit() {
        if (inited) return;
        synchronized (this) {
            if (inited) return;
            inited = true;
            Thread t = new Thread(new Runnable() {
                @Override
                public void run() {
                    doInit();
                }
            }, "jm-init");
            t.setDaemon(true);
            t.start();
            initThread = t;
        }
        refreshDomains();
        // 提前握手，首次解析不用再等 DNS + TLS
        if (!apiDomains.isEmpty()) Http.warmUp(apiDomains.get(0));
        if (!imgDomains.isEmpty()) Http.warmUp(imgDomains.get(0));
    }

    private void doInit() {
        try {
            loadApiDomainsFromServer();
        } catch (Throwable t) {
            Logs.w("jm", "更新接口域名失败: " + t.getMessage());
        }
        for (int attempt = 0; attempt < Math.min(3, Math.max(1, apiDomains.size())); attempt++) {
            try {
                Raw raw = request("/setting", new LinkedHashMap<String, String>(), false, attempt);
                String json = decryptJson(raw);
                JSONObject o = new JSONObject(json);
                String ver = o.optString("jm3_version", "");
                if (ver.length() > 0) appVersion = ver;
                String imgHost = o.optString("img_host", "");
                String host = hostOf(imgHost);
                if (host.length() > 0 && !imgDomains.contains(host)) {
                    imgDomains.add(0, host);
                }
                break;
            } catch (Throwable t) {
                Logs.w("jm", "初始化会话失败: " + t.getMessage());
            }
        }
        refreshDomains();
    }

    /** 后台测速并重排线路；不会阻塞解析与下载。 */
    public void refreshDomains() {
        boolean auto;
        try {
            auto = Cfg.autoDomain();
        } catch (Throwable t) {
            auto = true;
        }
        if (!auto || speedRunning) return;
        synchronized (this) {
            if (speedRunning) return;
            // 10 分钟内只测一次，避免启动阶段反复测速与解析抢带宽
            if (System.currentTimeMillis() - lastSpeedAt < 10 * 60 * 1000L) return;
            speedRunning = true;
            lastSpeedAt = System.currentTimeMillis();
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    // 让首次解析先用上连接，避免一启动就抢带宽
                    try {
                        Thread.sleep(2500);
                    } catch (InterruptedException ignored) {
                    }
                    final List<String> apis = new ArrayList<String>(apiDomains);
                    final List<String> imgs = new ArrayList<String>(imgDomains);
                    ExecutorService pool = Executors.newFixedThreadPool(6);
                    for (final String d : apis) {
                        pool.submit(new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    apiSpeed.put(d, Http.latency("https://" + d + "/setting", 2600));
                                } catch (Throwable t) {
                                    apiSpeed.put(d, 30000L);
                                }
                            }
                        });
                    }
                    for (final String d : imgs) {
                        pool.submit(new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    imgSpeed.put(d, Http.latency("https://" + d + "/", 2600));
                                } catch (Throwable t) {
                                    imgSpeed.put(d, 30000L);
                                }
                            }
                        });
                    }
                    pool.shutdown();
                    pool.awaitTermination(12, java.util.concurrent.TimeUnit.SECONDS);
                    sortBySpeed(apis, apiSpeed);
                    sortBySpeed(imgs, imgSpeed);
                    apiDomains.clear();
                    apiDomains.addAll(apis);
                    imgDomains.clear();
                    imgDomains.addAll(imgs);
                    apiPrefer = 0;
                    // 测速结束后重连最快的线路，保证后续请求直接复用连接
                    if (!apis.isEmpty()) Http.warmUp(apis.get(0));
                    if (!imgs.isEmpty()) Http.warmUp(imgs.get(0));
                    Logs.w("jm", "线路测速完成，解析首选 " + (apis.isEmpty() ? "-" : apis.get(0))
                            + "，图片首选 " + (imgs.isEmpty() ? "-" : imgs.get(0)));
                } catch (Throwable t) {
                    Logs.w("jm", "线路测速失败: " + t.getMessage());
                } finally {
                    speedRunning = false;
                }
            }
        }, "jm-speed").start();
    }

    private static void sortBySpeed(List<String> list, final Map<String, Long> speed) {
        Collections.sort(list, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                Long sa = speed.get(a);
                Long sb = speed.get(b);
                long va = sa == null ? Long.MAX_VALUE : sa;
                long vb = sb == null ? Long.MAX_VALUE : sb;
                if (va < vb) return -1;
                if (va > vb) return 1;
                return 0;
            }
        });
    }

    /** 供分片线程轮换使用的高速图片线路。 */
    public String imageDomainFor(int index) {
        List<String> list = imgDomains;
        if (list.isEmpty()) return "";
        int fast = Math.min(4, list.size());
        int i = index < 0 ? 0 : index;
        return list.get(i % fast);
    }

    private void loadApiDomainsFromServer() {
        String[] servers = new String[]{
                "https://rup4a04-c01.tos-ap-southeast-1.bytepluses.com/newsvr-2025.txt",
                "https://rup4a04-c02.tos-cn-hongkong.bytepluses.com/newsvr-2025.txt",
                "https://rup4a04-c03.tos-cn-beijing.bytepluses.com.cn/newsvr-2025.txt"
        };
        for (String server : servers) {
            try {
                Http.Resp r = Http.getQuick(server, baseHeaders(), 5000);
                if (r.code != 200) continue;
                String text = r.text().trim();
                int i = 0;
                while (i < text.length() && text.charAt(i) > 127) i++;
                text = text.substring(i).trim();
                if (text.length() == 0) continue;
                String json = Crypto.decrypt(text, "", DOMAIN_SECRET);
                JSONObject o = new JSONObject(json);
                JSONArray arr = o.optJSONArray("Server");
                if (arr == null || arr.length() == 0) continue;
                List<String> list = new ArrayList<String>();
                for (int k = 0; k < arr.length(); k++) {
                    String h = hostOf(arr.optString(k, ""));
                    if (h.length() > 0) list.add(h);
                }
                if (list.size() > 0) {
                    int added = 0;
                    for (String host : list) {
                        if (!apiDomains.contains(host)) {
                            apiDomains.add(host);
                            added++;
                        }
                    }
                    Logs.w("jm", "接口域名已补充: " + added + " 个");
                    return;
                }
            } catch (Throwable t) {
                Logs.w("jm", "域名服务器不可用: " + server);
            }
        }
    }

    private static String hostOf(String v) {
        if (v == null) return "";
        String s = v.trim();
        if (s.length() == 0) return "";
        try {
            if (s.startsWith("http://") || s.startsWith("https://")) {
                return new URL(s).getHost();
            }
        } catch (Exception ignored) {
        }
        int slash = s.indexOf('/');
        if (slash > 0) s = s.substring(0, slash);
        return s;
    }

    // ==================== 接口请求 ====================

    private static class Raw {
        final Http.Resp resp;
        final long ts;
        final String secret;

        Raw(Http.Resp resp, long ts, String secret) {
            this.resp = resp;
            this.ts = ts;
            this.secret = secret;
        }
    }

    private Raw request(String path, Map<String, String> params, boolean scrambleApi, int attempt)
            throws IOException {
        if (apiDomains.isEmpty()) throw new IOException("域名列表为空");
        return requestOn(apiDomains.get((apiPrefer + attempt) % apiDomains.size()),
                path, params, scrambleApi);
    }

    private Raw requestOn(String domain, String path, Map<String, String> params, boolean scrambleApi)
            throws IOException {
        long ts = System.currentTimeMillis() / 1000L;
        String secret = scrambleApi ? SECRET_2 : SECRET;
        String token = Crypto.md5Hex(ts + secret);
        Map<String, String> headers = baseHeaders();
        headers.put("token", token);
        headers.put("tokenparam", ts + "," + appVersion);
        String url = "https://" + domain + path + query(params);
        Http.Resp resp = Http.getQuick(url, headers, 9000);
        return new Raw(resp, ts, secret);
    }

    private String decryptJson(Raw raw) throws Exception {
        JSONObject o = jsonObject(raw.resp.text());
        int code = o.optInt("code", 0);
        String data = o.optString("data", "");
        if (code != 200 && code != 0) {
            String msg = o.optString("errorMsg", "");
            throw new IOException(msg.length() > 0 ? msg : ("请求失败(" + code + ")"));
        }
        if (data.length() == 0) throw new IOException("响应数据为空");
        return Crypto.decrypt(data, String.valueOf(raw.ts), raw.secret);
    }

    private String apiJson(final String path, final Map<String, String> params) throws Exception {
        final String cacheKey = path + "#" + (params == null ? "" : params.toString());
        CachedJson hit = detailCache.get(cacheKey);
        if (hit != null && hit.alive()) return hit.json;

        Exception last = null;
        // 刚确认可用的线路直接单发一次，避免每次都向多台域名重复请求
        String good = bestDomain;
        if (good.length() > 0 && System.currentTimeMillis() - lastGoodAt < 20000L) {
            try {
                Raw raw = requestOn(good, path, params, false);
                if (raw.resp.code >= 500) throw new IOException("服务异常 " + raw.resp.code);
                String json = decryptJson(raw);
                lastGoodAt = System.currentTimeMillis();
                putCache(cacheKey, json);
                return json;
            } catch (Exception e) {
                last = e;
                lastGoodAt = 0;
            }
        }

        int n = Math.min(3, Math.max(1, apiDomains.size()));
        if (n > 1) {
            // 同时向最快的几台线路发请求，谁先返回用谁，省掉逐个超时重试的时间
            List<java.util.concurrent.Callable<String>> jobs =
                    new ArrayList<java.util.concurrent.Callable<String>>();
            for (int i = 0; i < n; i++) {
                final String d = apiDomains.get((apiPrefer + i) % apiDomains.size());
                jobs.add(new java.util.concurrent.Callable<String>() {
                    @Override
                    public String call() throws Exception {
                        Raw raw = requestOn(d, path, params, false);
                        if (raw.resp.code >= 500) throw new IOException("服务异常 " + raw.resp.code);
                        String json = decryptJson(raw);
                        bestDomain = d;
                        return json;
                    }
                });
            }
            try {
                String json = hedgePool.invokeAny(jobs, 12, java.util.concurrent.TimeUnit.SECONDS);
                lastGoodAt = System.currentTimeMillis();
                putCache(cacheKey, json);
                return json;
            } catch (Exception e) {
                last = e;
            }
        }
        int tries = Math.min(6, Math.max(1, apiDomains.size()));
        // 竞速失败的域名已经在上面试过，这里只补试后面的域名
        for (int i = Math.min(n, tries); i < tries; i++) {
            try {
                Raw raw = request(path, params, false, i);
                if (raw.resp.code >= 500) throw new IOException("服务异常 " + raw.resp.code);
                String json = decryptJson(raw);
                apiPrefer = (apiPrefer + i) % apiDomains.size();
                lastGoodAt = System.currentTimeMillis();
                putCache(cacheKey, json);
                return json;
            } catch (Exception e) {
                last = e;
                sleep(120);
            }
        }
        throw last != null ? last : new IOException("请求失败");
    }

    private void putCache(String key, String json) {
        if (detailCache.size() > 300) detailCache.clear();
        detailCache.put(key, new CachedJson(json));
    }

    /** 清除内存中的详情缓存与测速结果（不影响 Cookie 与已下载内容）。 */
    public void clearMemoryCache() {
        detailCache.clear();
        apiSpeed.clear();
        imgSpeed.clear();
        scrambleCache.clear();
    }

    private Album albumFromApi(String id, int depth, Album existing) throws Exception {
        Map<String, String> params = new LinkedHashMap<String, String>();
        params.put("id", id);
        String json = apiJson("/album", params);
        JSONObject o = new JSONObject(json);
        String name = o.optString("name", "");
        if (name.length() == 0) throw new IOException("漫画信息为空");

        Album a = existing == null ? new Album() : existing;
        a.id = o.optString("id", id);
        if (a.name.length() == 0) a.name = name.trim();
        if (a.description.length() == 0) a.description = o.optString("description", "");
        if (a.image.length() == 0) a.image = o.optString("image", "");
        a.pageCount = o.optInt("total_photos", a.pageCount);

        if (a.author.length() == 0) {
            JSONArray authors = o.optJSONArray("author");
            if (authors != null && authors.length() > 0) a.author = authors.optString(0, "");
        }
        if (a.tags.isEmpty()) {
            JSONArray tags = o.optJSONArray("tags");
            if (tags != null) {
                for (int i = 0; i < tags.length(); i++) a.tags.add(tags.optString(i, ""));
            }
        }
        if (a.chapters.isEmpty()) {
            JSONArray series = o.optJSONArray("series");
            if (series != null) {
                for (int i = 0; i < series.length(); i++) {
                    JSONObject s = series.optJSONObject(i);
                    if (s == null) continue;
                    Chapter c = new Chapter();
                    c.id = s.optString("id", "");
                    c.name = s.optString("name", "");
                    c.sort = s.optInt("sort", i + 1);
                    if (c.id.length() > 0) a.chapters.add(c);
                }
            }
        }
        if (a.chapters.isEmpty()) {
            Chapter c = new Chapter();
            c.id = a.id;
            c.name = a.name;
            c.sort = 1;
            a.chapters.add(c);
        }
        java.util.Collections.sort(a.chapters, new java.util.Comparator<Chapter>() {
            @Override
            public int compare(Chapter x, Chapter y) {
                return x.sort - y.sort;
            }
        });
        String sid = o.optString("series_id", "0");
        if (depth == 0 && sid.length() > 0 && !sid.equals("0") && !sid.equals(a.id)) {
            return albumFromApi(sid, 1, null);
        }
        return a;
    }

    private Chapter chapterFromApi(String id) throws Exception {
        Map<String, String> params = new LinkedHashMap<String, String>();
        params.put("id", id);
        String json = apiJson("/chapter", params);
        JSONObject o = new JSONObject(json);
        Chapter c = new Chapter();
        c.id = o.optString("id", id);
        c.name = o.optString("name", "");
        c.seriesId = o.optString("series_id", "0");
        JSONArray series = o.optJSONArray("series");
        if (series != null) {
            for (int i = 0; i < series.length(); i++) {
                JSONObject s = series.optJSONObject(i);
                if (s == null) continue;
                if (s.optString("id", "").equals(c.id)) {
                    c.sort = s.optInt("sort", 1);
                    break;
                }
            }
        }
        JSONArray images = o.optJSONArray("images");
        if (images == null) throw new IOException("章节图片列表为空");
        for (int i = 0; i < images.length(); i++) {
            String n = images.optString(i, "");
            if (n.length() > 0) c.images.add(n);
        }
        if (c.images.isEmpty()) throw new IOException("章节图片列表为空");
        String cached = scrambleCache.get(c.id);
        if (cached == null && c.seriesId != null && !"0".equals(c.seriesId)) {
            cached = scrambleCache.get(c.seriesId);
        }
        // 同一本子所有章节的 scramble_id 相同，取到后复用，避免每章多一次请求
        c.scrambleId = cached != null ? cached : String.valueOf(JmUtil.SCRAMBLE_220980);
        c.imageDomain = imgDomains.isEmpty() ? "" : imgDomains.get(0);
        return c;
    }

    /** 取 scramble_id（按 album 缓存，整个本子只请求一次）。 */
    public String scrambleIdFor(String photoId, String albumId) {
        String key = albumId != null && albumId.length() > 0 ? albumId : photoId;
        String cached = scrambleCache.get(key);
        if (cached != null) return cached;
        cached = scrambleCache.get(photoId);
        if (cached != null) {
            scrambleCache.put(key, cached);
            return cached;
        }
        String sid = getScrambleId(photoId);
        scrambleCache.put(photoId, sid);
        scrambleCache.put(key, sid);
        return sid;
    }

    private String getScrambleId(String photoId) {
        try {
            Map<String, String> params = new LinkedHashMap<String, String>();
            params.put("id", photoId);
            params.put("mode", "vertical");
            params.put("page", "0");
            params.put("app_img_shunt", "1");
            params.put("express", "off");
            params.put("v", String.valueOf(System.currentTimeMillis() / 1000L));
            Raw raw = request("/chapter_view_template", params, true, 0);
            Matcher m = Pattern.compile("var scramble_id = (\\d+);").matcher(raw.resp.text());
            if (m.find()) return m.group(1);
        } catch (Throwable t) {
            Logs.w("jm", "获取图片参数失败: " + t.getMessage());
        }
        try {
            String html = htmlPage("/photo/" + photoId);
            Matcher m = Pattern.compile("var scramble_id = (\\d+);").matcher(html);
            if (m.find()) return m.group(1);
        } catch (Throwable t) {
            Logs.w("jm", "网页获取图片参数失败: " + t.getMessage());
        }
        return String.valueOf(JmUtil.SCRAMBLE_220980);
    }

    // ==================== 网页回退 ====================

    private String htmlDomain() throws IOException {
        if (htmlDomain != null && htmlDomain.length() > 0) return htmlDomain;
        String domain = null;
        try {
            String url = "https://jm365.work/3YeBdF";
            Map<String, String> h = htmlHeaders("18comic.vip");
            for (int i = 0; i < 6; i++) {
                Http.Resp r = Http.raw(url, h);
                if (r.location.length() == 0) break;
                url = new URL(new URL(url), r.location).toString();
                if (r.code == 302) {
                    domain = hostOf(url);
                    break;
                }
            }
        } catch (Throwable t) {
            Logs.w("jm", "网页域名探测失败: " + t.getMessage());
        }
        if (domain == null) {
            try {
                Http.Resp r = Http.get("https://jmcomicgo.org", htmlHeaders("jmcomicgo.org"));
                Matcher m = Pattern.compile("[\\w-]+\\.\\w+/?").matcher(r.text());
                while (m.find()) {
                    String cand = m.group().replace("/", "");
                    if ((cand.contains("jm") || cand.contains("comic"))
                            && !cand.contains("jmcomicgo") && cand.contains(".")) {
                        domain = cand;
                        break;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        if (domain == null) domain = "18comic.vip";
        htmlDomain = domain;
        return htmlDomain;
    }

    private String htmlPage(String path) throws IOException {
        String d = htmlDomain();
        Http.Resp r = Http.get("https://" + d + path, htmlHeaders(d));
        if (r.code != 200) throw new IOException("网页请求失败 " + r.code);
        String text = r.text();
        Matcher m = Pattern.compile("base64DecodeUtf8\\(\"(.*?)\"\\)", Pattern.DOTALL).matcher(text);
        if (m.find()) {
            try {
                byte[] raw = android.util.Base64.decode(m.group(1), android.util.Base64.DEFAULT);
                return new String(raw, "UTF-8");
            } catch (Exception ignored) {
            }
        }
        return text;
    }

    private Album albumFromHtml(String id) throws Exception {
        String html = htmlPage("/album/" + id);
        Album a = new Album();
        a.id = firstGroup(html, "<span class=\"number\">.*?：JM(\\d+)</span>", id);
        a.name = JmUtil.stripTags(firstGroup(html, "id=\"book-name\"[^>]*?>([\\s\\S]*?)<", ""));
        if (a.name.length() == 0) throw new IOException("网页未找到漫画名称");
        a.description = JmUtil.stripTags(firstGroup(html, "[叙敘]述：([\\s\\S]*?)</h2>", ""));
        a.pageCount = (int) JmUtil.parseLong(firstGroup(html, "<span class=\"pagecount\">.*?:(\\d+)</span>", "0"), 0);
        String authors = firstGroup(html, "<span itemprop=\"author\" data-type=\"author\">([\\s\\S]*?)</span>", "");
        Matcher am = Pattern.compile("<a[^>]*?>\\s*(\\S*)\\s*</a>").matcher(authors);
        while (am.find() && a.author.length() == 0) a.author = JmUtil.unescape(am.group(1));
        String tagsBlock = firstGroup(html, "<span itemprop=\"genre\" data-type=\"tags\">([\\s\\S]*?)</span>", "");
        Matcher tm = Pattern.compile("<a[^>]*?>\\s*(\\S*)\\s*</a>").matcher(tagsBlock);
        while (tm.find()) a.tags.add(JmUtil.unescape(tm.group(1)));
        Matcher em = Pattern.compile("data-album=\"(\\d+)\"[^>]*>[\\s\\S]*?第(\\d+)[话話]([\\s\\S]*?)<[\\s\\S]*?>").matcher(html);
        while (em.find()) {
            Chapter c = new Chapter();
            c.id = em.group(1);
            c.sort = (int) JmUtil.parseLong(em.group(2), a.chapters.size() + 1);
            c.name = JmUtil.stripTags(em.group(3));
            a.chapters.add(c);
        }
        if (a.chapters.isEmpty()) {
            Chapter c = new Chapter();
            c.id = a.id;
            c.name = a.name;
            c.sort = 1;
            a.chapters.add(c);
        }
        return a;
    }

    private Chapter chapterFromHtml(String id) throws Exception {
        String html = htmlPage("/photo/" + id);
        Chapter c = new Chapter();
        c.id = firstGroup(html, "<meta property=\"og:url\" content=\".*?/photo/(\\d+)/?.*?\">", id);
        c.name = JmUtil.stripTags(firstGroup(html, "<title>([\\s\\S]*?)\\|.*</title>", id));
        c.scrambleId = firstGroup(html, "var scramble_id = (\\d+);", String.valueOf(JmUtil.SCRAMBLE_220980));
        String domain = firstGroup(html, "src=\"https://(.*?)/media/albums/blank", "");
        if (domain.length() == 0) domain = firstGroup(html, "data-original=\"https://(.*?)/media/", "");
        c.imageDomain = domain;
        String arr = firstGroup(html, "var page_arr = (\\[.*?\\]);", "");
        if (arr.length() > 0) {
            JSONArray images = new JSONArray(arr);
            for (int i = 0; i < images.length(); i++) {
                String n = images.optString(i, "");
                if (n.length() > 0) c.images.add(n);
            }
        }
        if (c.images.isEmpty()) {
            Matcher m = Pattern.compile("data-original=\"[^\"]*?/media/photos/" + c.id + "/([^\"?]+)").matcher(html);
            while (m.find()) {
                String n = m.group(1);
                if (!c.images.contains(n)) c.images.add(n);
            }
        }
        if (c.images.isEmpty()) throw new IOException("网页未找到图片列表");
        return c;
    }

    // ==================== 工具 ====================

    private static Map<String, String> baseHeaders() {
        Map<String, String> h = new LinkedHashMap<String, String>();
        h.put("Accept-Encoding", "gzip, deflate");
        h.put("user-agent", UA);
        return h;
    }

    private static Map<String, String> imageHeaders(String domain) {
        Map<String, String> h = new LinkedHashMap<String, String>();
        h.put("Accept", "image/avif,image/webp,image/apng,image/svg+xml,image/*,*/*;q=0.8");
        h.put("Accept-Encoding", "identity");
        h.put("X-Requested-With", "com.JMComic3.app");
        h.put("Referer", "https://" + domain);
        h.put("Accept-Language", "zh-CN,zh;q=0.9,en-US;q=0.8,en;q=0.7");
        h.put("user-agent", UA);
        return h;
    }

    private static Map<String, String> htmlHeaders(String domain) {
        Map<String, String> h = new LinkedHashMap<String, String>();
        h.put("accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
        h.put("accept-language", "zh-CN,zh;q=0.9");
        h.put("user-agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                + "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36");
        h.put("authority", domain);
        h.put("referer", "https://" + domain + "/");
        return h;
    }

    private static String query(Map<String, String> params) {
        if (params == null || params.isEmpty()) return "";
        StringBuilder sb = new StringBuilder("?");
        for (Map.Entry<String, String> e : params.entrySet()) {
            if (e.getKey() == null || e.getValue() == null) continue;
            if (sb.length() > 1) sb.append('&');
            try {
                sb.append(URLEncoder.encode(e.getKey(), "UTF-8")).append('=')
                        .append(URLEncoder.encode(e.getValue(), "UTF-8"));
            } catch (Exception ignored) {
            }
        }
        return sb.toString();
    }

    private static JSONObject jsonObject(String text) throws Exception {
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) throw new IOException("响应格式异常");
        return new JSONObject(text.substring(start, end + 1));
    }

    private static String firstGroup(String text, String pattern, String def) {
        if (text == null) return def;
        Matcher m = Pattern.compile(pattern).matcher(text);
        if (m.find()) {
            String v = m.group(1);
            return v == null ? def : v.trim();
        }
        return def;
    }

    private static String digits(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') sb.append(c);
        }
        return sb.toString();
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
        }
    }
}
