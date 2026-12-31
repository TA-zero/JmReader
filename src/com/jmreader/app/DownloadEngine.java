package com.jmreader.app;

import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/** 下载引擎：多任务调度、分页并发、限速、重试与断点续传。 */
public class DownloadEngine {
    public interface Listener {
        void onTasksChanged();

        void onMessage(String msg);
    }

    /** 可动态调整上限的并发闸门。 */
    private static final class ConcurrencyLimiter {
        private int limit = 8;
        private int active = 0;

        synchronized void setLimit(int v) {
            limit = Math.max(1, v);
            notifyAll();
        }

        synchronized void acquire() throws InterruptedException {
            while (active >= limit) wait();
            active++;
        }

        synchronized void release() {
            if (active > 0) active--;
            notifyAll();
        }
    }

    private static DownloadEngine instance;

    private final List<ComicTask> tasks = new ArrayList<ComicTask>();
    private final List<Listener> listeners = new ArrayList<Listener>();
    private final Set<String> running = new HashSet<String>();
    private final Map<String, Long> lastBytes = new HashMap<String, Long>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService coordinator = Executors.newCachedThreadPool();
    private final Object lock = new Object();
    private final RateLimiter limiter = new RateLimiter();
    /** 全局同时下载的图片数，跟随设置里的并发数动态生效。 */
    private final ConcurrencyLimiter imageLimiter = new ConcurrencyLimiter();
    /** 解码/编码独立线程池，避免 CPU 解码拖慢网络下载。 */
    private final ExecutorService decodePool = Executors.newFixedThreadPool(
            Math.max(2, Math.min(16, Runtime.getRuntime().availableProcessors() + 4)));
    private boolean loaded = false;
    private boolean legacyReset = false;
    private volatile boolean pausedAll = false;
    private boolean tickerRunning = false;
    private long lastNotify = 0;

    private DownloadEngine() {
    }

    public static synchronized DownloadEngine get() {
        if (instance == null) instance = new DownloadEngine();
        return instance;
    }

    public void addListener(Listener l) {
        synchronized (listeners) {
            if (!listeners.contains(l)) listeners.add(l);
        }
    }

    public void removeListener(Listener l) {
        synchronized (listeners) {
            listeners.remove(l);
        }
    }

    public List<ComicTask> tasks() {
        synchronized (tasks) {
            return new ArrayList<ComicTask>(tasks);
        }
    }

    public synchronized void ensureLoaded() {
        if (loaded) return;
        loaded = true;
        List<ComicTask> list = TaskStore.load();
        boolean migrated = false;
        synchronized (tasks) {
            tasks.clear();
            for (ComicTask t : list) {
                if (t.state == ComicTask.ST_RUNNING || t.state == ComicTask.ST_QUEUED) {
                    // 进程被杀时正在下载，重进后自动续传
                    t.state = ComicTask.ST_PAUSED;
                    if (t.donePages < t.totalPages || t.totalPages <= 0) t.autoResume = true;
                }
                if (t.imgVersion < 4) {
                    // 旧版本图片分块参数有误，标记为待重新下载
                    if (t.donePages > 0 || t.state == ComicTask.ST_DONE) {
                        migrated = true;
                    }
                    t.donePages = 0;
                    if (t.state == ComicTask.ST_DONE) t.state = ComicTask.ST_PAUSED;
                    t.error = "";
                }
                tasks.add(t);
            }
        }
        if (migrated) save();
        legacyReset = migrated;
    }

    /** 本次启动是否把旧版本下载任务标记为待重新下载。 */
    public boolean legacyReset() {
        return legacyReset;
    }

    /** 应用上次被系统杀掉时正在下载的任务，启动后自动续传。 */
    public void resumeInterrupted() {
        ensureLoaded();
        boolean any = false;
        synchronized (tasks) {
            for (ComicTask t : tasks) {
                if (t.autoResume && t.state != ComicTask.ST_DONE
                        && (t.totalPages <= 0 || t.donePages < t.totalPages)) {
                    t.state = ComicTask.ST_QUEUED;
                    t.pauseRequested = false;
                    t.stopRequested = false;
                    any = true;
                }
            }
        }
        if (any) {
            pausedAll = false;
            save();
            pump();
            DownloadService.start(Ctx.app());
        }
    }

    public ComicTask findByAlbum(String albumId) {
        synchronized (tasks) {
            for (ComicTask t : tasks) {
                if (t.albumId.equals(albumId)) return t;
            }
        }
        return null;
    }

    public ComicTask add(Album album) {
        ensureLoaded();
        // 同一本只允许一个任务，避免两个任务并发写同一目录导致图片损坏
        ComicTask existing = findByAlbum(album.id);
        if (existing != null) return existing;
        ComicTask t = new ComicTask();
        t.localId = String.valueOf(System.currentTimeMillis()) + "-" + album.id;
        t.albumId = album.id;
        t.title = album.name;
        t.dirName = JmUtil.safeName(album.name);
        t.totalPages = Math.max(0, album.pageCount);
        t.imgVersion = 4;
        t.created = System.currentTimeMillis();
        t.updated = t.created;
        t.state = ComicTask.ST_QUEUED;
        synchronized (tasks) {
            tasks.add(t);
        }
        save();
        notifyChanged();
        return t;
    }

    public void start(ComicTask t) {
        if (t == null || t.state == ComicTask.ST_DONE) return;
        pausedAll = false;
        t.pauseRequested = false;
        t.stopRequested = false;
        t.state = ComicTask.ST_QUEUED;
        t.autoResume = true;
        t.error = "";
        save();
        pump();
    }

    public void pause(ComicTask t) {
        if (t == null || t.state == ComicTask.ST_DONE) return;
        t.pauseRequested = true;
        t.autoResume = false;
        if (t.state == ComicTask.ST_RUNNING) {
            t.state = ComicTask.ST_PAUSED;
        } else {
            t.state = ComicTask.ST_PAUSED;
        }
        save();
        notifyChanged();
    }

    public void pauseAll() {
        pausedAll = true;
        synchronized (tasks) {
            for (ComicTask t : tasks) {
                if (t.state == ComicTask.ST_RUNNING || t.state == ComicTask.ST_QUEUED) {
                    t.pauseRequested = true;
                    t.autoResume = false;
                    t.state = ComicTask.ST_PAUSED;
                }
            }
        }
        save();
        notifyChanged();
        message("已暂停全部任务");
    }

    public void resumeAll() {
        pausedAll = false;
        synchronized (tasks) {
            for (ComicTask t : tasks) {
                if (t.state == ComicTask.ST_PAUSED) {
                    t.pauseRequested = false;
                    t.state = ComicTask.ST_QUEUED;
                }
            }
        }
        save();
        pump();
        message("已开始全部任务");
    }

    public void remove(ComicTask t, final boolean deleteFiles) {
        if (t == null) return;
        t.stopRequested = true;
        synchronized (tasks) {
            tasks.remove(t);
        }
        save();
        notifyChanged();
        if (deleteFiles) {
            coordinator.submit(new Runnable() {
                @Override
                public void run() {
                    for (int i = 0; i < 60 && isRunning(t.localId); i++) {
                        try {
                            Thread.sleep(250);
                        } catch (InterruptedException ignored) {
                        }
                    }
                    try {
                        Vault.Dir dir = Vault.openDir(t.storeKind, t.dirUri);
                        if (dir != null) dir.delete();
                    } catch (Exception e) {
                        Logs.w("engine", "删除目录失败: " + e.getMessage());
                    }
                }
            });
        }
    }

    private boolean isRunning(String localId) {
        synchronized (lock) {
            return running.contains(localId);
        }
    }

    public void startAllVisible() {
        pausedAll = false;
        synchronized (tasks) {
            for (ComicTask t : tasks) {
                if (t.state == ComicTask.ST_PAUSED || t.state == ComicTask.ST_QUEUED) {
                    t.pauseRequested = false;
                    t.state = ComicTask.ST_QUEUED;
                }
            }
        }
        save();
        pump();
    }

    public int activeCount() {
        int n = 0;
        synchronized (tasks) {
            for (ComicTask t : tasks) {
                if (t.state == ComicTask.ST_RUNNING || t.state == ComicTask.ST_QUEUED) n++;
            }
        }
        return n;
    }

    // ==================== 调度 ====================

    private void pump() {
        if (pausedAll) return;
        synchronized (lock) {
            while (running.size() < Cfg.maxTasks()) {
                ComicTask next = null;
                synchronized (tasks) {
                    for (ComicTask t : tasks) {
                        if (t.state == ComicTask.ST_QUEUED) {
                            next = t;
                            break;
                        }
                    }
                }
                if (next == null) break;
                next.state = ComicTask.ST_RUNNING;
                next.pauseRequested = false;
                next.stopRequested = false;
                running.add(next.localId);
                lastBytes.put(next.localId, next.bytes);
                final ComicTask task = next;
                coordinator.submit(new Runnable() {
                    @Override
                    public void run() {
                        runTask(task);
                    }
                });
            }
        }
        save();
        notifyChanged();
        startTicker();
        DownloadService.refresh(Ctx.app());
    }

    private void startTicker() {
        if (tickerRunning) return;
        tickerRunning = true;
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                boolean active = false;
                synchronized (tasks) {
                    for (ComicTask t : tasks) {
                        if (t.state == ComicTask.ST_RUNNING) {
                            Long prev = lastBytes.get(t.localId);
                            long before = prev == null ? t.bytes : prev;
                            t.speed = (int) Math.max(0, t.bytes - before);
                            lastBytes.put(t.localId, t.bytes);
                            active = true;
                        } else {
                            t.speed = 0;
                        }
                    }
                }
                notifyChanged();
                DownloadService.refresh(Ctx.app());
                if (active) {
                    main.postDelayed(this, 1000);
                } else {
                    tickerRunning = false;
                }
            }
        }, 1000);
    }

    private void runTask(final ComicTask t) {
        String error = null;
        boolean stop = false;
        try {
            Album album = JmClient.get().getAlbum(t.albumId);
            if (album.name != null && album.name.length() > 0) t.title = album.name;
            Vault vault = Vault.current();
            Vault.Dir dir = null;
            if (t.dirUri != null && t.dirUri.length() > 0) {
                try {
                    dir = Vault.openDir(t.storeKind, t.dirUri);
                } catch (Exception e) {
                    dir = null;
                }
            }
            if (dir == null) {
                dir = findExistingDir(vault, t.title);
                if (dir != null) {
                    t.dirUri = dir.uri();
                    t.dirName = dir.name();
                    t.storeKind = vault.kind();
                    save();
                }
            }
            if (dir == null) {
                String dirName = JmUtil.safeName(t.title);
                if (Cfg.noMedia() && !dirName.startsWith(".")) dirName = "." + dirName;
                dir = createUniqueDir(vault, dirName);
                if (dir == null) throw new Exception("无法创建保存目录");
                t.dirUri = dir.uri();
                t.dirName = dir.name();
                t.storeKind = vault.kind();
            }
            if (t.imgVersion < 4) {
                if (Cfg.noMedia() && dir.name() != null && !dir.name().startsWith(".")) {
                    Vault.Dir hidden = createUniqueDir(vault, "." + JmUtil.safeName(t.title));
                    if (hidden != null) {
                        try {
                            dir.delete();
                        } catch (Exception ignored) {
                        }
                        dir = hidden;
                        t.dirUri = dir.uri();
                        t.dirName = dir.name();
                        t.storeKind = vault.kind();
                    }
                }
                // 清理旧版本按错误分块参数保存的图片
                for (Vault.Item it : dir.list()) {
                    if (it.name().toLowerCase().endsWith(".jpg")) it.delete();
                }
                t.donePages = 0;
                t.bytes = 0;
                t.imgVersion = 4;
                save();
                try {
                    dir = Vault.openDir(t.storeKind, t.dirUri);
                } catch (Exception ignored) {
                }
            }
            writeMeta(dir, t, album);
            ensureImageMarker(dir);
            if (Cfg.noMedia()) ensureNomedia(dir);

            // 并发获取各章节图片列表，避免多章节漫画串行拉取过慢
            final List<Chapter> chapters = new ArrayList<Chapter>();
            final int chapterWorkers = Math.min(4, Math.max(1, album.chapters.size()));
            ExecutorService chapterPool = Executors.newFixedThreadPool(chapterWorkers);
            final CountDownLatch chapterLatch = new CountDownLatch(album.chapters.size());
            final List<Chapter> chapterResult = java.util.Collections.synchronizedList(
                    new ArrayList<Chapter>(album.chapters.size()));
            final AtomicInteger chapterError = new AtomicInteger(0);
            for (final Chapter info : album.chapters) {
                chapterPool.submit(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            if (t.stopRequested || t.pauseRequested) return;
                            Chapter full = JmClient.get().getChapter(info.id);
                            if (full.name == null || full.name.length() == 0) full.name = info.name;
                            if (info.sort > 0) full.sort = info.sort;
                            if (full.sort <= 0) full.sort = 1;
                            chapterResult.add(full);
                        } catch (Exception e) {
                            chapterError.incrementAndGet();
                            Logs.w("engine", "章节信息获取失败 " + info.id + ": " + e.getMessage());
                        } finally {
                            chapterLatch.countDown();
                        }
                    }
                });
            }
            chapterPool.shutdown();
            chapterLatch.await();
            chapters.addAll(chapterResult);
            java.util.Collections.sort(chapters, new java.util.Comparator<Chapter>() {
                @Override
                public int compare(Chapter x, Chapter y) {
                    return x.sort - y.sort;
                }
            });
            if (chapterError.get() > 0) {
                // 缺章节会导致页数统计不准，直接失败重试，避免标记为已完成
                throw new Exception("章节信息获取失败，请稍后重试");
            }
            if (t.stopRequested || t.pauseRequested) {
                stop = true;
            } else {
                if (!chapters.isEmpty()) {
                    // 整本共用同一个 scramble_id，只请求一次，省掉每章一次解析请求
                    final String sid = JmClient.get().scrambleIdFor(chapters.get(0).id, album.id);
                    for (Chapter c : chapters) c.scrambleId = sid;
                }
                int total = 0;
                for (Chapter c : chapters) total += c.images.size();
                // 目录只扫描一次，避免每个章节都重新列举（SAF 列举很慢）
                final Set<String> pageNames = Collections.synchronizedSet(listImages(dir));
                int existing = pageNames.size();
                if (total > 0 || existing > 0) t.totalPages = Math.max(total, existing);
                // 以磁盘上实际存在的页数为准，实现真正的断点续传
                t.donePages = Math.min(existing, t.totalPages);
                writeMeta(dir, t, album);
                boolean first = true;
                for (Chapter c : chapters) {
                    if (t.stopRequested || t.pauseRequested) {
                        stop = true;
                        break;
                    }
                    downloadChapter(t, dir, c, first, pageNames);
                    first = false;
                }
                if (!stop) {
                    t.donePages = pageNames.size();
                    saveCoverIfMissing(dir);
                    writeMeta(dir, t, album);
                }
            }
        } catch (Throwable e) {
            error = JmClient.get().friendly(e);
            Logs.w("engine", "下载失败 " + t.title + ": " + e);
        } finally {
            synchronized (lock) {
                running.remove(t.localId);
            }
            t.speed = 0;
            t.updated = System.currentTimeMillis();
            if (!t.stopRequested) {
                if (error != null) {
                    t.state = ComicTask.ST_ERROR;
                    t.autoResume = false;
                    t.error = error;
                    message("下载失败：" + t.title + "（" + error + "）");
                } else if (stop || t.pauseRequested || pausedAll) {
                    t.state = ComicTask.ST_PAUSED;
                } else {
                    t.state = ComicTask.ST_DONE;
                    t.autoResume = false;
                    if (t.donePages > t.totalPages) t.totalPages = t.donePages;
                    message("下载完成：" + t.title);
                    if (Cfg.autoDelRecord()) {
                        // 只删除下载记录，本地文件保留（阅读页按目录扫描仍可见）
                        synchronized (tasks) {
                            tasks.remove(t);
                        }
                    }
                }
            }
            save();
            notifyChanged();
            DownloadService.refresh(Ctx.app());
            pump();
        }
    }

    private void downloadChapter(final ComicTask t, final Vault.Dir dir, final Chapter c,
                                 final boolean firstChapter, final Set<String> existing) throws Exception {
        if (c.images.isEmpty()) return;
        int workers = Math.min(Cfg.threads(), c.images.size());
        if (workers < 1) workers = 1;
        imageLimiter.setLimit(Cfg.threads());
        ExecutorService pool = Executors.newFixedThreadPool(workers);
        final CountDownLatch latch = new CountDownLatch(c.images.size());
        final AtomicInteger errors = new AtomicInteger(0);
        final String prefix = String.format(java.util.Locale.US, "%03d-", c.sort);
        for (int i = 0; i < c.images.size(); i++) {
            final int pageNo = i + 1;
            final String imgName = c.images.get(i);
            final String fileName = prefix + String.format(java.util.Locale.US, "%03d.jpg", pageNo);
            if (existing.contains(fileName)) {
                latch.countDown();
                continue;
            }
            pool.submit(new Runnable() {
                @Override
                public void run() {
                    try {
                        if (t.stopRequested || t.pauseRequested) return;
                        downloadPage(t, dir, c, imgName, fileName, pageNo, firstChapter, existing);
                    } catch (Exception e) {
                        errors.incrementAndGet();
                        Logs.w("engine", "分页下载失败 " + fileName + ": " + e.getMessage());
                    } finally {
                        latch.countDown();
                    }
                }
            });
        }
        pool.shutdown();
        latch.await();
        if (errors.get() > 0 && !t.pauseRequested && !t.stopRequested) {
            throw new Exception(errors.get() + " 页下载失败");
        }
    }

    private void downloadPage(final ComicTask t, final Vault.Dir dir, final Chapter c,
                              final String imgName, final String fileName, final int pageNo,
                              final boolean cover, final Set<String> existing) throws Exception {
        imageLimiter.setLimit(Cfg.threads());
        imageLimiter.acquire();
        final byte[] data;
        try {
            if (t.stopRequested || t.pauseRequested) return;
            data = fetchImage(t, c, imgName);
        } finally {
            imageLimiter.release();
        }
        Future<?> job = decodePool.submit(new Runnable() {
            @Override
            public void run() {
                try {
                    savePage(t, dir, data, c, imgName, fileName, pageNo, cover);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }
        });
        try {
            job.get();
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof Exception) throw (Exception) cause;
            throw new Exception(cause == null ? "图片保存失败" : cause.getMessage());
        }
        existing.add(fileName);
    }

    /** 仅做网络下载（受并发闸门限制），解码与编码交给 decodePool。 */
    private byte[] fetchImage(ComicTask t, Chapter c, String imgName) throws Exception {
        int attempts = Math.max(1, Cfg.retry() + 1);
        Exception last = null;
        for (int i = 0; i < attempts; i++) {
            if (t.stopRequested || t.pauseRequested) throw new Exception("已取消");
            try {
                final long[] lastRead = new long[]{0};
                return JmClient.get().image(c, imgName, new Http.Progress() {
                    @Override
                    public void onProgress(long read, long total) {
                        long delta = read - lastRead[0];
                        if (delta > 0) {
                            lastRead[0] = read;
                            synchronized (t) {
                                t.bytes += delta;
                            }
                            limiter.consume(delta);
                        }
                    }
                });
            } catch (Exception e) {
                last = e;
                try {
                    Thread.sleep(250 + i * 150);
                } catch (InterruptedException ignored) {
                }
            }
        }
        throw last != null ? last : new Exception("下载失败");
    }

    private void savePage(ComicTask t, Vault.Dir dir, byte[] data, Chapter c, String imgName,
                          String fileName, int pageNo, boolean cover) throws Exception {
        Bitmap bm = ImageCodec.decode(data, c.id, imgName, c.scrambleId);
        if (bm == null) throw new Exception("图片解码失败");
        byte[] jpg = ImageCodec.jpeg(bm, 92);
        if (jpg == null || jpg.length == 0) {
            bm.recycle();
            throw new Exception("图片编码失败");
        }
        if (cover && pageNo == 1) saveCover(dir, bm);
        bm.recycle();
        // 同名文件先删除再写入，避免 SAF 自动改名产生 "(1)" 副本或并发写坏同一文件
        synchronized (fileLock(dir.uri() + "/" + fileName)) {
            try {
                Vault.Item old = dir.find(fileName);
                if (old != null) old.delete();
            } catch (Throwable ignored) {
            }
            Vault.Item item = dir.createFile(fileName, "image/jpeg");
            if (item == null) throw new Exception("创建文件失败");
            OutputStream os = item.openOut();
            try {
                os.write(jpg);
                os.flush();
            } finally {
                os.close();
            }
        }
        synchronized (t) {
            t.donePages++;
        }
        notifyThrottled();
    }

    private void saveCover(Vault.Dir dir, Bitmap bm) {
        Bitmap cover = null;
        try {
            cover = ImageCodec.scaled(bm, 480);
            byte[] jpg = ImageCodec.jpeg(cover, 88);
            synchronized (fileLock(dir.uri() + "/cover.jpg")) {
                try {
                    Vault.Item old = dir.find("cover.jpg");
                    if (old != null) old.delete();
                } catch (Throwable ignored) {
                }
                Vault.Item item = dir.createFile("cover.jpg", "image/jpeg");
                if (item == null) return;
                OutputStream os = item.openOut();
                try {
                    os.write(jpg);
                    os.flush();
                } finally {
                    os.close();
                }
            }
        } catch (Exception e) {
            Logs.w("engine", "封面保存失败: " + e.getMessage());
        } finally {
            if (cover != null && cover != bm && !cover.isRecycled()) cover.recycle();
        }
    }

    private static final java.util.Map<String, Object> FILE_LOCKS = new java.util.HashMap<String, Object>();

    private static Object fileLock(String key) {
        synchronized (FILE_LOCKS) {
            Object l = FILE_LOCKS.get(key);
            if (l == null) {
                l = new Object();
                FILE_LOCKS.put(key, l);
            }
            return l;
        }
    }

    private void saveCoverIfMissing(Vault.Dir dir) {
        try {
            if (dir.find("cover.jpg") != null) return;
            Vault.Item first = null;
            for (Vault.Item it : dir.list()) {
                if (it.name().endsWith(".jpg") && !it.name().equals("cover.jpg")) {
                    if (first == null || it.name().compareTo(first.name()) < 0) first = it;
                }
            }
            if (first == null) return;
            java.io.InputStream is = first.openIn();
            byte[] data = readAll(is);
            Bitmap bm = ImageCodec.decode(data, "", first.name(), "0");
            if (bm != null) {
                saveCover(dir, bm);
                bm.recycle();
            }
        } catch (Exception e) {
            Logs.w("engine", "补封面失败: " + e.getMessage());
        }
    }

    private static byte[] readAll(java.io.InputStream is) throws Exception {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
        is.close();
        return bos.toByteArray();
    }

    private Set<String> listImages(Vault.Dir dir) {
        Set<String> names = new HashSet<String>();
        for (Vault.Item it : dir.list()) {
            if (it.name().endsWith(".jpg") && !it.name().equals("cover.jpg")) names.add(it.name());
        }
        return names;
    }

    private Vault.Dir findExistingDir(Vault vault, String title) {
        try {
            String base = JmUtil.safeName(title);
            String[] names = new String[]{base, "." + base};
            for (String name : names) {
                Vault.Item it = vault.root().find(name);
                if (it != null && it.isDir()) {
                    Vault.Dir dir = Vault.openDir(vault.kind(), it.uri());
                    if (dir != null) return dir;
                }
            }
        } catch (Exception e) {
            Logs.w("engine", "查找已有目录失败: " + e.getMessage());
        }
        return null;
    }

    private Vault.Dir createUniqueDir(Vault vault, String base) throws Exception {
        Vault.Dir root = vault.root();
        String name = base;
        for (int i = 2; i < 60; i++) {
            if (root.find(name) == null) {
                return root.childDir(name, true);
            }
            name = base + " (" + i + ")";
        }
        return root.childDir(base + " (" + System.currentTimeMillis() + ")", true);
    }

    private void ensureImageMarker(Vault.Dir dir) {
        try {
            if (dir.find("imgv3.ok") != null) return;
            Vault.Item it = dir.createFile("imgv3.ok", "text/plain");
            OutputStream os = it.openOut();
            os.write("3".getBytes("UTF-8"));
            os.close();
        } catch (Exception e) {
            Logs.w("engine", "写入图片版本标记失败: " + e.getMessage());
        }
    }

    private void ensureNomedia(Vault.Dir dir) {
        try {
            if (dir.find(".nomedia") != null) return;
            Vault.Item it = dir.createFile(".nomedia", "text/plain");
            OutputStream os = it.openOut();
            os.write(new byte[0]);
            os.close();
        } catch (Exception e) {
            Logs.w("engine", "写入 .nomedia 失败: " + e.getMessage());
        }
    }

    private void writeMeta(Vault.Dir dir, ComicTask t, Album album) {
        try {
            JSONObject o = new JSONObject();
            o.put("title", t.title);
            o.put("albumId", t.albumId);
            o.put("pages", t.totalPages);
            o.put("done", t.donePages);
            o.put("updated", System.currentTimeMillis());
            if (album != null) {
                o.put("author", album.author);
                o.put("description", album.description);
                o.put("chapterCount", album.chapters.size());
            }
            byte[] data = o.toString().getBytes("UTF-8");
            Vault.Item it = dir.createFile("meta.json", "application/json");
            OutputStream os = it.openOut();
            os.write(data);
            os.flush();
            os.close();
        } catch (Exception e) {
            Logs.w("engine", "写入信息失败: " + e.getMessage());
        }
    }

    // ==================== 通知 ====================

    public void save() {
        TaskStore.save(tasks);
    }

    private void notifyThrottled() {
        long now = System.currentTimeMillis();
        if (now - lastNotify < 400) return;
        lastNotify = now;
        notifyChanged();
        DownloadService.refresh(Ctx.app());
    }

    public void notifyChanged() {
        final List<Listener> copy;
        synchronized (listeners) {
            copy = new ArrayList<Listener>(listeners);
        }
        if (copy.isEmpty()) return;
        main.post(new Runnable() {
            @Override
            public void run() {
                for (Listener l : copy) {
                    try {
                        l.onTasksChanged();
                    } catch (Throwable ignored) {
                    }
                }
            }
        });
    }

    private void message(final String msg) {
        Logs.w("engine", msg);
        final List<Listener> copy;
        synchronized (listeners) {
            copy = new ArrayList<Listener>(listeners);
        }
        main.post(new Runnable() {
            @Override
            public void run() {
                for (Listener l : copy) {
                    try {
                        l.onMessage(msg);
                    } catch (Throwable ignored) {
                    }
                }
            }
        });
    }

    /** 全局速度限制（按 KB/s 平滑节流）。 */
    private static class RateLimiter {
        private long nextFree = 0;

        synchronized void consume(long bytes) {
            int kb = Cfg.speedKb();
            if (kb <= 0 || bytes <= 0) return;
            long now = System.currentTimeMillis();
            if (nextFree < now) nextFree = now;
            long need = bytes * 1000L / (kb * 1024L);
            long wait = nextFree - now;
            nextFree += need;
            if (wait > 0) {
                try {
                    Thread.sleep(wait);
                } catch (InterruptedException ignored) {
                }
            }
        }
    }
}
