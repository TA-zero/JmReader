package com.jmreader.app;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 全屏纵向阅读器。 */
public class ReaderActivity extends Activity implements DownloadEngine.Listener {
    private ComicTask task;
    private Vault.Dir dir;
    private File unpackDir;
    private final List<Vault.Item> pages = new ArrayList<Vault.Item>();
    /** 每页原始宽高，用于事先按比例占位，避免图片加载完成后高度变化导致跳屏。 */
    private final List<int[]> pageSizes = new ArrayList<int[]>();
    private final List<ImageView> views = new ArrayList<ImageView>();
    private final List<Bitmap> bitmaps = new ArrayList<Bitmap>();
    private final List<Boolean> loadedFlags = new ArrayList<Boolean>();

    private FrameLayout root;
    private ObsScrollView scroll;
    private LinearLayout container;
    private TextView progressView;
    private ModalHost modal;
    private ModalHost subModal;
    private ToastHost toasts;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService loader = Executors.newFixedThreadPool(2);
    /** 在线图片：多线程并发下载/解码，退出软件后缓存会被清理。 */
    private final ExecutorService onlinePool = Executors.newFixedThreadPool(3);
    private java.io.File onlineCacheDir = null;
    private LruCache<String, Bitmap> cache;
    private int currentPage = 1;
    private boolean destroyed = false;
    private int gapPx = 0;
    private int layoutWidth = 0;
    private long lastVisibleUpdate = 0;
    private String bookTitle = "";
    private String dirUri = "";
    private String storeKind = "";
    /** 阅读进度键：本地按目录 uri，在线按漫画编号 + 章节号。 */
    private String progressKey = "";
    private boolean progressRestored = false;
    /** 当前本子的 JM 号码（用于阅读设置中展示与复制），后台读取 meta.json 后补齐。 */
    private volatile String albumId = "";
    private FrameLayout loadingOverlay;
    private ProgressView loadingBar;
    private TextView loadingLabel;

    /** 在线（云端）阅读：不落盘，按章节实时拉取并还原图片。 */
    private boolean online = false;
    private String onlineChapterId = "";
    private String onlineChapterName = "";
    private Chapter onlineChapter;
    private final List<String> onlineNames = new ArrayList<String>();
    private final List<Chapter> onlineChapters = new ArrayList<Chapter>();
    private TextView chapterChip;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ctx.init(this);
        if (Cfg.noShot()) {
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        }
        DownloadEngine.get().ensureLoaded();
        DownloadEngine.get().addListener(this);
        bookTitle = getIntent().getStringExtra("title");
        dirUri = getIntent().getStringExtra("dirUri");
        storeKind = getIntent().getStringExtra("storeKind");
        online = getIntent().getBooleanExtra("online", false);
        String intentChapter = getIntent().getStringExtra("chapterId");
        onlineChapterId = intentChapter == null ? "" : intentChapter.trim();
        String intentChapterName = getIntent().getStringExtra("chapterName");
        onlineChapterName = intentChapterName == null ? "" : intentChapterName;
        String extraAlbumId = getIntent().getStringExtra("albumId");
        if (extraAlbumId != null) albumId = extraAlbumId.trim();
        if (bookTitle == null) bookTitle = "";
        if (dirUri == null || dirUri.length() == 0) {
            String localId = getIntent().getStringExtra("localId");
            for (ComicTask t : DownloadEngine.get().tasks()) {
                if (t.localId.equals(localId)) {
                    task = t;
                    bookTitle = t.title;
                    dirUri = t.dirUri;
                    storeKind = t.storeKind;
                    break;
                }
            }
        }
        if ((dirUri == null || dirUri.length() == 0) && !online) {
            finish();
            return;
        }
        if (task != null) {
            if (bookTitle == null || bookTitle.length() == 0) bookTitle = task.title;
            if (albumId.length() == 0 && task.albumId != null) albumId = task.albumId.trim();
        }
        // 本地阅读的进度键就是目录 uri；在线阅读在拿到章节号后再补
        if (!online && dirUri != null) progressKey = "L:" + dirUri;
        final int maxMem = (int) (Runtime.getRuntime().maxMemory() / 8);
        int cacheSize = Math.min(40 * 1024 * 1024, Math.max(12 * 1024 * 1024, maxMem));
        cache = new LruCache<String, Bitmap>(cacheSize) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return value.getByteCount();
            }
        };
        buildUi();
        applyReadingSettings();
        if (online) {
            loadChapterListAsync();
            openOnlineChapter(onlineChapterId, onlineChapterName);
        } else {
            loadPagesAsync();
        }
    }

    private void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF0D0F12);

        scroll = new ObsScrollView(this);
        scroll.setBackgroundColor(0xFF0D0F12);
        container = Ui.col(this);
        container.setGravity(Gravity.CENTER_HORIZONTAL);
        container.setPadding(0, Ui.dp(this, 56), 0, Ui.dp(this, 36));
        scroll.addView(container, new android.widget.ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        FrameLayout topBar = new FrameLayout(this);
        GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xD9000000, 0x00000000});
        topBar.setBackground(gd);
        topBar.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        LinearLayout topRow = Ui.row(this);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        IconView back = new IconView(this).icon(IconView.BACK).color(0xFFFFFFFF);
        LinearLayout backWrap = Ui.row(this);
        backWrap.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24)));
        Ui.pad(backWrap, 6, 6, 6, 6);
        Ui.click(backWrap, new Runnable() {
            @Override
            public void run() {
                finish();
            }
        });
        topRow.addView(backWrap);
        TextView title = Ui.tv(this, bookTitle, 16, 0xFFFFFFFF, true);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = Ui.dp(this, 10);
        topRow.addView(title, tlp);

        chapterChip = Ui.tv(this, "", 12, 0xFFFFFFFF, true);
        chapterChip.setSingleLine(true);
        chapterChip.setEllipsize(android.text.TextUtils.TruncateAt.END);
        chapterChip.setMaxWidth(Ui.dp(this, 118));
        chapterChip.setBackground(Ui.bg(0x33FFFFFF, 12, this));
        chapterChip.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
        chapterChip.setVisibility(View.GONE);
        Ui.click(chapterChip, new Runnable() {
            @Override
            public void run() {
                openChapterPicker();
            }
        });
        LinearLayout.LayoutParams chp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chp.leftMargin = Ui.dp(this, 8);
        topRow.addView(chapterChip, chp);

        topBar.addView(topRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        FrameLayout.LayoutParams tbp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 56));
        tbp.gravity = Gravity.TOP;
        root.addView(topBar, tbp);

        LinearLayout statusBar = Ui.row(this);
        progressView = Ui.tv(this, "1 / " + pageCount(), 13, 0xE6FFFFFF, false);
        progressView.setGravity(Gravity.CENTER);
        statusBar.addView(progressView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        FrameLayout.LayoutParams sbp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbp.gravity = Gravity.BOTTOM;
        sbp.leftMargin = Ui.dp(this, 16);
        sbp.rightMargin = Ui.dp(this, 16);
        sbp.bottomMargin = Ui.dp(this, 14);
        root.addView(statusBar, sbp);

        toasts = new ToastHost(this);
        root.addView(toasts, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        modal = new ModalHost(this);
        root.addView(modal, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        subModal = new ModalHost(this);
        root.addView(subModal, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        scroll.setOnScroll(new ObsScrollView.OnScroll() {
            @Override
            public void onScroll(int y, int maxY) {
                updateVisible(y);
            }
        });
        Ui.click(scroll, new Runnable() {
            @Override
            public void run() {
                // 单击不做处理，避免误触
            }
        });
        View.OnLongClickListener longPress = new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                ReadingDialog.show(modal, subModal, new Runnable() {
                    @Override
                    public void run() {
                        applyReadingSettings();
                        applyGap();
                        if (scroll != null) scroll.resetZoom();
                    }
                }, albumId, toasts, resetCurrentProgress());
                return true;
            }
        };
        scroll.setOnLongClickListener(longPress);
        container.setOnLongClickListener(longPress);

        setContentView(root);
        buildLoadingOverlay();
    }

    /** 解压压缩包时的全屏进度层。 */
    private void buildLoadingOverlay() {
        loadingOverlay = new FrameLayout(this);
        loadingOverlay.setBackgroundColor(0xE6000000);
        LinearLayout box = Ui.col(this);
        box.setGravity(Gravity.CENTER);
        loadingLabel = Ui.tv(this, "正在解压…", 15, 0xFFFFFFFF, false);
        box.addView(loadingLabel);
        loadingBar = new ProgressView(this);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                Ui.dp(this, 220), Ui.dp(this, 8));
        blp.topMargin = Ui.dp(this, 14);
        box.addView(loadingBar, blp);
        loadingOverlay.addView(box, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER));
        loadingOverlay.setVisibility(View.GONE);
        root.addView(loadingOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void showUnpackProgress(final int percent) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (destroyed || loadingOverlay == null) return;
                loadingOverlay.setVisibility(View.VISIBLE);
                loadingBar.setProgress(percent / 100f);
                loadingLabel.setText("正在解压… " + percent + "%");
            }
        });
    }

    private void hideUnpackProgress() {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (loadingOverlay != null) loadingOverlay.setVisibility(View.GONE);
            }
        });
    }

    private int pageCount() {
        return online ? onlineNames.size() : pages.size();
    }

    /** 在线解析/加载时的进度提示。 */
    private void showLoading(final String label, final int percent) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (destroyed || loadingOverlay == null) return;
                loadingOverlay.setVisibility(View.VISIBLE);
                loadingBar.setProgress(percent / 100f);
                loadingLabel.setText(label);
            }
        });
    }

    /** 在线阅读：后台取章节列表，供右上角换章使用。 */
    private void loadChapterListAsync() {
        if (albumId.length() == 0) return;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final Album album = JmClient.get().getAlbum(albumId);
                    if (album == null) return;
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (destroyed) return;
                            onlineChapters.clear();
                            onlineChapters.addAll(album.chapters);
                            updateChapterChip();
                        }
                    });
                } catch (Throwable t) {
                    Logs.w("reader", "在线章节列表失败: " + t.getMessage());
                }
            }
        }).start();
    }

    /** 打开在线章节：先解析章节图片列表，再逐页拉取。 */
    private void openOnlineChapter(final String chapterId, final String chapterName) {
        if (destroyed) return;
        // 切换章节前先把当前章节的进度存下来
        saveProgress();
        showLoading("正在解析章节…", 10);
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String cid = chapterId == null ? "" : chapterId.trim();
                    String cname = chapterName == null ? "" : chapterName;
                    if (cid.length() == 0) {
                        if (albumId.length() == 0) throw new java.io.IOException("缺少漫画编号");
                        Album album = JmClient.get().getAlbum(albumId);
                        if (album.chapters.isEmpty()) throw new java.io.IOException("没有可用章节");
                        Chapter first = album.chapters.get(0);
                        cid = first.id;
                        if (cname.length() == 0) cname = first.name;
                        final List<Chapter> chapters = new ArrayList<Chapter>(album.chapters);
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                if (destroyed) return;
                                onlineChapters.clear();
                                onlineChapters.addAll(chapters);
                                updateChapterChip();
                            }
                        });
                    }
                    onlineChapterId = cid;
                    showLoading("正在获取图片列表…", 35);
                    final Chapter c = JmClient.get().getChapter(cid);
                    String sid = JmClient.get().scrambleIdFor(c.id, albumId);
                    if (sid != null && sid.length() > 0) c.scrambleId = sid;
                    final String finalName = cname;
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (destroyed) return;
                            onlineChapter = c;
                            onlineChapterName = c.name != null && c.name.length() > 0
                                    ? c.name : finalName;
                            setupOnlinePages();
                            updateChapterChip();
                        }
                    });
                } catch (Throwable t) {
                    final String msg = "在线解析失败：" + JmClient.get().friendly(t);
                    Logs.w("reader", msg);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (destroyed) return;
                            hideUnpackProgress();
                            toasts.toast(msg);
                            if (views.isEmpty()) finish();
                        }
                    });
                }
            }
        }).start();
    }

    /** 用当前在线章节的图片列表重建阅读视图。 */
    private void setupOnlinePages() {
        if (onlineChapter == null) return;
        onlineNames.clear();
        onlineNames.addAll(onlineChapter.images);
        if (onlineNames.isEmpty()) {
            hideUnpackProgress();
            toasts.toast("本章没有图片");
            if (views.isEmpty()) finish();
            return;
        }
        if (cache != null) cache.evictAll();
        pages.clear();
        pageSizes.clear();
        loadedFlags.clear();
        for (int i = 0; i < onlineNames.size(); i++) {
            pageSizes.add(new int[]{0, 0});
            loadedFlags.add(Boolean.FALSE);
        }
        // 每章一个缓存目录：退出软件时统一清理，未退出时再次进入直接读缓存
        try {
            String safeAlbum = (albumId == null || albumId.length() == 0) ? "unknown" : albumId;
            String safeChapter = onlineChapter.id == null ? "0" : onlineChapter.id;
            onlineCacheDir = new java.io.File(
                    new java.io.File(LocalCache.onlineDir(), safeAlbum), safeChapter);
            if (!onlineCacheDir.exists()) onlineCacheDir.mkdirs();
        } catch (Throwable ignored) {
            onlineCacheDir = null;
        }
        buildPageViews();
        layoutWidth = getResources().getDisplayMetrics().widthPixels;
        currentPage = 1;
        progressView.setText("1 / " + onlineNames.size());
        scroll.scrollTo(0, 0);
        hideUnpackProgress();
        updateVisible(0);
        // 在线按「漫画 + 章节」分别记住进度
        progressKey = "O:" + (albumId == null ? "" : albumId)
                + ":" + (onlineChapter.id == null ? "" : onlineChapter.id);
        progressRestored = false;
        restoreProgress();
    }

    private java.io.File onlinePageFile(int index) {
        if (onlineCacheDir == null) return null;
        String name = onlineNames.get(index).replaceAll("[\\\\/:*?\"<>|]", "_");
        return new java.io.File(onlineCacheDir, index + "_" + name + ".jpg");
    }

    /** 下载并解码一页，写入磁盘缓存；已缓存则跳过。 */
    private void prepareOnlinePage(int index) {
        if (destroyed || !online || onlineChapter == null) return;
        if (index < 0 || index >= onlineNames.size()) return;
        java.io.File f = onlinePageFile(index);
        if (f == null || (f.exists() && f.length() > 512)) return;
        try {
            byte[] data = JmClient.get().image(onlineChapter, onlineNames.get(index), null);
            Bitmap bm = ImageCodec.decode(data, onlineChapter.id, onlineNames.get(index),
                    onlineChapter.scrambleId);
            if (bm == null) return;
            int target = (int) (getResources().getDisplayMetrics().widthPixels * 1.2f);
            Bitmap scaled = ImageCodec.scaled(bm, target);
            if (scaled != null) bm = scaled;
            byte[] jpg = ImageCodec.jpeg(bm, 92);
            if (jpg != null && f != null) {
                java.io.FileOutputStream fo = new java.io.FileOutputStream(f);
                fo.write(jpg);
                fo.close();
            }
        } catch (Throwable t) {
            Logs.w("reader", "在线预取失败: " + t.getMessage());
        }
    }

    private void updateChapterChip() {
        if (chapterChip == null) return;
        if (!online) {
            chapterChip.setVisibility(View.GONE);
            return;
        }
        String label = onlineChapterName.length() > 0 ? onlineChapterName : "选择章节";
        if (onlineChapters.size() > 1) label = label + " \u25BE";
        chapterChip.setText(label);
        chapterChip.setVisibility(View.VISIBLE);
    }

    private void openChapterPicker() {
        if (!online) return;
        if (onlineChapters.isEmpty()) {
            toasts.toast("正在获取章节列表…");
            loadChapterListAsync();
            return;
        }
        String[] opts = new String[onlineChapters.size()];
        int cur = 0;
        for (int i = 0; i < onlineChapters.size(); i++) {
            Chapter c = onlineChapters.get(i);
            String n = c.name != null && c.name.length() > 0 ? c.name : ("第 " + (i + 1) + " 章");
            opts[i] = (c.sort > 0 ? c.sort + ". " : "") + n;
            if (c.id.equals(onlineChapterId)) cur = i;
        }
        Dialogs.choice(modal, "选择章节", "共 " + opts.length + " 章", opts, cur,
                new Dialogs.Choice() {
                    @Override
                    public void onChoice(int index) {
                        Chapter c = onlineChapters.get(index);
                        openOnlineChapter(c.id, c.name);
                    }
                });
    }

    /** 在线页按实际比例占位，已在上方的页面高度变化时补偿滚动，避免跳屏。 */
    private void applyPageSize(int index, int w, int h) {
        if (index < 0 || index >= pageSizes.size()) return;
        int[] old = pageSizes.get(index);
        if (old != null && old[0] == w && old[1] == h) return;
        pageSizes.set(index, new int[]{w, h});
        if (index >= views.size()) return;
        int width = layoutWidth > 0 ? layoutWidth
                : getResources().getDisplayMetrics().widthPixels;
        ViewGroup.LayoutParams raw = views.get(index).getLayoutParams();
        if (!(raw instanceof LinearLayout.LayoutParams)) return;
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) raw;
        int oldH = lp.height;
        int newH = heightFor(index, width);
        if (oldH == newH) return;
        lp.height = newH;
        views.get(index).setLayoutParams(lp);
        // 放大状态下滚动单位是「屏幕像素」，高度变化量需要按倍率换算
        if (index < currentPage - 1) {
            scroll.scrollBy(0, Math.round((newH - oldH) * scroll.zoomScale()));
        }
    }

    private void applyReadingSettings() {
        int orient = Cfg.rdInt(Cfg.K_ORIENT, 0);
        int o;
        if (orient == 1) o = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT;
        else if (orient == 2) o = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE;
        else if (orient == 3) o = ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR;
        else o = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;
        if (getRequestedOrientation() != o) setRequestedOrientation(o);

        boolean full = Cfg.rdBool(Cfg.K_FULLSCREEN, true);
        Window w = getWindow();
        if (full) {
            w.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            w.getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        } else {
            w.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
        }
        if (Cfg.rdBool(Cfg.K_KEEP_ON, true)) {
            w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        WindowManager.LayoutParams lp = w.getAttributes();
        if (Cfg.rdBool(Cfg.K_CUSTOM_BRIGHT, false)) {
            int b = Cfg.rdInt(Cfg.K_BRIGHTNESS, 35);
            lp.screenBrightness = Math.max(0.02f, Math.min(1f, b / 100f));
        } else {
            lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        }
        w.setAttributes(lp);
        applyGap();
        updateStatusVisibility();
    }

    private void applyGap() {
        gapPx = Ui.dp(this, Cfg.rdBool(Cfg.K_PAGE_GAP, false) ? 12 : 0);
        for (ImageView v : views) {
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            if (lp instanceof LinearLayout.LayoutParams) {
                ((LinearLayout.LayoutParams) lp).bottomMargin = gapPx;
                v.setLayoutParams(lp);
            }
        }
    }

    /** 按屏幕宽度和每页原始比例固定高度，图片加载前后布局完全不变。 */
    private void applyPageHeights() {
        if (views.isEmpty()) return;
        int width = getResources().getDisplayMetrics().widthPixels;
        if (width <= 0) return;
        layoutWidth = width;
        for (int i = 0; i < views.size(); i++) {
            ViewGroup.LayoutParams raw = views.get(i).getLayoutParams();
            if (!(raw instanceof LinearLayout.LayoutParams)) continue;
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) raw;
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            lp.height = heightFor(i, width);
            lp.bottomMargin = gapPx;
            views.get(i).setLayoutParams(lp);
        }
    }

    private int heightFor(int index, int width) {
        int[] sz = index >= 0 && index < pageSizes.size() ? pageSizes.get(index) : null;
        if (sz != null && sz[0] > 0 && sz[1] > 0) {
            long h = Math.round((double) width * sz[1] / sz[0]);
            return (int) Math.max(Ui.dp(this, 80), Math.min(h, (long) width * 50));
        }
        // 尺寸未知时也给定固定占位高度，保证滚动过程不跳动
        return (int) (width * 1.4f);
    }

    private void updateStatusVisibility() {
        if (progressView != null) {
            progressView.setVisibility(Cfg.rdBool(Cfg.K_SHOW_PROGRESS, true) ? View.VISIBLE : View.GONE);
        }
    }

    /** 列出目录内的图片页（排除封面与元数据），按文件名排序。 */
    private static List<Vault.Item> collectImages(Vault.Dir dir) {
        List<Vault.Item> list = new ArrayList<Vault.Item>();
        if (dir == null) return list;
        for (Vault.Item it : dir.list()) {
            String n = it.name().toLowerCase();
            if (n.equals("cover.jpg") || n.equals("meta.json")) continue;
            if (n.endsWith(".jpg") || n.endsWith(".png") || n.endsWith(".webp")
                    || n.endsWith(".gif")) {
                list.add(it);
            }
        }
        Collections.sort(list, new Comparator<Vault.Item>() {
            @Override
            public int compare(Vault.Item a, Vault.Item b) {
                return a.name().compareToIgnoreCase(b.name());
            }
        });
        return list;
    }

    private void loadPagesAsync() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    dir = Vault.openDir(storeKind, dirUri);
                } catch (Exception e) {
                    dir = null;
                }
                if (albumId.length() == 0) {
                    String fromMeta = readAlbumIdFromMeta(dir);
                    if (fromMeta.length() > 0) albumId = fromMeta;
                }
                List<Vault.Item> found = collectImages(dir);
                if (found.isEmpty() && dir != null && PackUtil.isPacked(dir)) {
                    final int totalPages = PackUtil.packedPages(dir);
                    File temp = PackUtil.tempDirFor(dirUri);
                    showUnpackProgress(0);
                    try {
                        PackUtil.unpack(dir.find(PackUtil.ZIP), temp, totalPages,
                                new PackUtil.Progress() {
                                    @Override
                                    public void onProgress(int percent) {
                                        showUnpackProgress(percent);
                                    }
                                });
                        unpackDir = temp;
                        Vault.Dir tmp = Vault.openDir(Vault.KIND_FILE, temp.getAbsolutePath());
                        found = collectImages(tmp);
                        hideUnpackProgress();
                    } catch (Throwable t) {
                        Logs.w("reader", "解压失败: " + t.getMessage());
                        final String msg = "解压失败：" + t.getMessage();
                        PackUtil.deleteDir(temp);
                        hideUnpackProgress();
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                if (!destroyed) {
                                    toasts.toast(msg);
                                    finish();
                                }
                            }
                        });
                        return;
                    }
                }
                final List<Vault.Item> list = found;
                // 只读文件头拿到每页尺寸，用于提前占位，阅读时不跳屏；并行读取加快首屏
                final int count = list.size();
                final int[] ws = new int[count];
                final int[] hs = new int[count];
                final java.util.concurrent.CountDownLatch scanLatch =
                        new java.util.concurrent.CountDownLatch(count);
                ExecutorService scanPool = Executors.newFixedThreadPool(
                        Math.max(1, Math.min(4, count)));
                for (int i = 0; i < count; i++) {
                    final int idx = i;
                    final Vault.Item it = list.get(i);
                    scanPool.submit(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                int[] sz = readSize(it);
                                ws[idx] = sz[0];
                                hs[idx] = sz[1];
                            } finally {
                                scanLatch.countDown();
                            }
                        }
                    });
                }
                scanPool.shutdown();
                try {
                    scanLatch.await();
                } catch (InterruptedException ignored) {
                }
                final List<int[]> sizes = new ArrayList<int[]>(count);
                for (int i = 0; i < count; i++) sizes.add(new int[]{ws[i], hs[i]});
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (destroyed) return;
                        pages.clear();
                        pages.addAll(list);
                        pageSizes.clear();
                        pageSizes.addAll(sizes);
                        if (pages.isEmpty()) {
                            toasts.toast("未找到已下载的图片");
                            finish();
                            return;
                        }
                        buildPageViews();
                        loadedFlags.clear();
                        for (int i = 0; i < pages.size(); i++) loadedFlags.add(Boolean.FALSE);
                        progressView.setText("1 / " + pages.size());
                        updateVisible(0);
                        restoreProgress();
                    }
                });
            }
        }).start();
    }

    private void buildPageViews() {
        container.removeAllViews();
        views.clear();
        bitmaps.clear();
        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        int total = pageCount();
        for (int i = 0; i < total; i++) {
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setBackgroundColor(0xFF161920);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, heightFor(i, screenWidth));
            lp.bottomMargin = gapPx;
            container.addView(iv, lp);
            views.add(iv);
            bitmaps.add(null);
            final int index = i;
            iv.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    ReadingDialog.show(modal, subModal, new Runnable() {
                        @Override
                        public void run() {
                            applyReadingSettings();
                            applyGap();
                            if (scroll != null) scroll.resetZoom();
                        }
                    }, albumId, toasts, resetCurrentProgress());
                    return true;
                }
            });
        }
        layoutWidth = screenWidth;
    }

    /** 从目录 meta.json 读取 albumId，供阅读设置里展示/复制 JM 号码。 */
    private static String readAlbumIdFromMeta(Vault.Dir dir) {
        if (dir == null) return "";
        InputStream is = null;
        try {
            Vault.Item meta = dir.find("meta.json");
            if (meta == null) return "";
            is = meta.openIn();
            byte[] data = readAll(is);
            org.json.JSONObject o = new org.json.JSONObject(new String(data, "UTF-8"));
            String id = o.optString("albumId", "");
            return id == null ? "" : id.trim();
        } catch (Throwable t) {
            Logs.w("reader", "读取本子码失败: " + t.getMessage());
            return "";
        } finally {
            if (is != null) {
                try {
                    is.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    /** 只解码图片头获取宽高，不加载像素，速度快、内存占用极小。 */
    private static int[] readSize(Vault.Item item) {
        InputStream is = null;
        try {
            is = item.openIn();
            BitmapFactory.Options opt = new BitmapFactory.Options();
            opt.inJustDecodeBounds = true;
            BitmapFactory.decodeStream(is, null, opt);
            if (opt.outWidth > 0 && opt.outHeight > 0) {
                return new int[]{opt.outWidth, opt.outHeight};
            }
        } catch (Throwable t) {
            Logs.w("reader", "读取图片尺寸失败: " + t.getMessage());
        } finally {
            if (is != null) {
                try {
                    is.close();
                } catch (Exception ignored) {
                }
            }
        }
        return new int[]{0, 0};
    }

    /** 内容坐标 y 对应的页面下标（视口顶部那一页）。 */
    private int indexAt(int y) {
        if (views.isEmpty()) return -1;
        int top = y + Ui.dp(this, 56);
        for (int i = 0; i < views.size(); i++) {
            if (views.get(i).getBottom() > top) return i;
        }
        return views.size() - 1;
    }

    /** 记录当前看到第几页、页内偏移多少；放大状态下按倍率换算回内容坐标。 */
    private void saveProgress() {
        if (destroyed || scroll == null || views.isEmpty()) return;
        if (progressKey.length() == 0 || !Cfg.keepProgress()) return;
        try {
            float z = scroll.zoomScale();
            int y = Math.round(scroll.getScrollY() / (z <= 0.01f ? 1f : z));
            int idx = indexAt(y);
            if (idx < 0) return;
            int off = y - views.get(idx).getTop();
            if (off < 0) off = 0;
            ProgressStore.save(progressKey, idx, off);
        } catch (Throwable ignored) {
        }
    }

    /** 打开漫画后回到上次看到的位置。 */
    private void restoreProgress() {
        if (progressRestored || views.isEmpty()) return;
        progressRestored = true;
        if (progressKey.length() == 0 || !Cfg.keepProgress()) return;
        final ProgressStore.Item it = ProgressStore.get(progressKey);
        if (it == null || (it.page <= 0 && it.offset <= 0)) return;
        final int page = Math.max(0, Math.min(it.page, views.size() - 1));
        container.post(new Runnable() {
            @Override
            public void run() {
                if (destroyed || views.isEmpty() || page >= views.size()) return;
                int y = views.get(page).getTop() + it.offset - Ui.dp(ReaderActivity.this, 56);
                if (y < 0) y = 0;
                scroll.scrollTo(0, y);
                lastVisibleUpdate = 0;
                updateVisible(y);
            }
        });
    }

    /** 阅读设置里的「重置阅读进度」：只清当前这本（在线为当前章节）。 */
    private Runnable resetCurrentProgress() {
        return new Runnable() {
            @Override
            public void run() {
                if (progressKey.length() == 0) {
                    if (toasts != null) toasts.toast("当前没有阅读进度记录");
                    return;
                }
                ProgressStore.remove(progressKey);
                // 本次阅读会话不再写回，否则退出时又会把进度存回去
                progressKey = "";
                if (toasts != null) toasts.toast("已重置当前漫画的阅读进度");
            }
        };
    }

    private void updateVisible(int scrollY) {
        if (destroyed) return;
        if (views.isEmpty()) return;
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastVisibleUpdate < 80) return;
        lastVisibleUpdate = now;
        int top = scrollY + Ui.dp(this, 56);
        int first = 0;
        for (int i = 0; i < views.size(); i++) {
            View v = views.get(i);
            if (v.getBottom() > top + Ui.dp(this, 20)) {
                first = i;
                break;
            }
        }
        currentPage = first + 1;
        if (Cfg.rdBool(Cfg.K_SHOW_PROGRESS, true)) {
            progressView.setText(currentPage + " / " + pageCount());
        }
        // 在线模式一次多加载几页，多线程并行，减少逐张等待
        int ahead = online ? 7 : 4;
        for (int i = Math.max(0, first - 2); i <= Math.min(pageCount() - 1, first + ahead); i++) {
            loadPage(i);
        }
        for (int i = 0; i < views.size(); i++) {
            if (i < first - 6 || i > first + 8) {
                ImageView iv = views.get(i);
                if (iv.getDrawable() != null) {
                    iv.setImageDrawable(null);
                }
                Bitmap bm = bitmaps.get(i);
                if (bm != null) {
                    bitmaps.set(i, null);
                    loadedFlags.set(i, Boolean.FALSE);
                }
            }
        }
    }

    private void loadPage(final int index) {
        if (destroyed) return;
        if (index < 0 || index >= pageCount()) return;
        if (loadedFlags.get(index)) return;
        loadedFlags.set(index, Boolean.TRUE);
        if (online) {
            loadOnlinePage(index);
            return;
        }
        final Vault.Item item = pages.get(index);
        Bitmap cached = cache.get(item.name());
        if (cached != null && !cached.isRecycled()) {
            applyBitmap(index, cached, false);
            return;
        }
        final int target = (int) (getResources().getDisplayMetrics().widthPixels * 1.2f);
        try {
            loader.submit(new Runnable() {
                @Override
                public void run() {
                    Bitmap bm = null;
                    InputStream is = null;
                    try {
                        is = item.openIn();
                        byte[] data = readAll(is);
                        BitmapFactory.Options bounds = new BitmapFactory.Options();
                        bounds.inJustDecodeBounds = true;
                        BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
                        int sample = 1;
                        while (bounds.outWidth / (sample * 2) >= target
                                || bounds.outHeight / sample > 12000) {
                            sample *= 2;
                        }
                        BitmapFactory.Options opt = new BitmapFactory.Options();
                        opt.inSampleSize = sample;
                        opt.inPreferredConfig = Bitmap.Config.RGB_565;
                        bm = BitmapFactory.decodeByteArray(data, 0, data.length, opt);
                    } catch (Throwable t) {
                        Logs.w("reader", "图片加载失败: " + t.getMessage());
                    } finally {
                        if (is != null) {
                            try {
                                is.close();
                            } catch (Exception ignored) {
                            }
                        }
                    }
                    final Bitmap result = bm;
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (destroyed) {
                                if (result != null) result.recycle();
                                return;
                            }
                            if (result == null) {
                                loadedFlags.set(index, Boolean.FALSE);
                                return;
                            }
                            cache.put(item.name(), result);
                            applyBitmap(index, result, false);
                        }
                    });
                }
            });
        } catch (Throwable t) {
            loadedFlags.set(index, Boolean.FALSE);
        }
    }

    /** 在线页：边下边读，只在内存缓存，不写入磁盘。 */
    private void loadOnlinePage(final int index) {
        final Chapter c = onlineChapter;
        if (c == null || index < 0 || index >= onlineNames.size()) {
            loadedFlags.set(index, Boolean.FALSE);
            return;
        }
        final String name = onlineNames.get(index);
        final String key = c.id + "/" + name;
        Bitmap cached = cache.get(key);
        if (cached != null && !cached.isRecycled()) {
            applyBitmap(index, cached, false);
            return;
        }
        try {
            // 多线程并发：先确保页面已下载（有磁盘缓存则跳过），再解码显示
            onlinePool.submit(new Runnable() {
                @Override
                public void run() {
                    prepareOnlinePage(index);
                    Bitmap bm = null;
                    int w = 0;
                    int h = 0;
                    try {
                        java.io.File f = onlinePageFile(index);
                        if (f != null && f.exists() && f.length() > 512) {
                            InputStream is = new java.io.FileInputStream(f);
                            byte[] data = readAll(is);
                            is.close();
                            BitmapFactory.Options bounds = new BitmapFactory.Options();
                            bounds.inJustDecodeBounds = true;
                            BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
                            w = bounds.outWidth;
                            h = bounds.outHeight;
                            bounds.inJustDecodeBounds = false;
                            bounds.inPreferredConfig = Bitmap.Config.RGB_565;
                            bm = BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
                        }
                    } catch (Throwable t) {
                        Logs.w("reader", "在线图片加载失败: " + t.getMessage());
                    }
                    final Bitmap result = bm;
                    final int fw = w;
                    final int fh = h;
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (destroyed) {
                                if (result != null) result.recycle();
                                return;
                            }
                            if (result == null) {
                                loadedFlags.set(index, Boolean.FALSE);
                                return;
                            }
                            if (fw > 0 && fh > 0) applyPageSize(index, fw, fh);
                            cache.put(key, result);
                            applyBitmap(index, result, false);
                        }
                    });
                }
            });
        } catch (Throwable t) {
            loadedFlags.set(index, Boolean.FALSE);
        }
    }

    private void applyBitmap(int index, Bitmap bm, boolean owned) {
        if (index < 0 || index >= views.size()) return;
        ImageView iv = views.get(index);
        iv.setImageBitmap(bm);
        bitmaps.set(index, bm);
    }

    private static byte[] readAll(InputStream is) throws Exception {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
        return bos.toByteArray();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (Cfg.rdBool(Cfg.K_VOL_KEYS, true)
                && (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP)) {
            boolean down = keyCode == KeyEvent.KEYCODE_VOLUME_DOWN;
            if (Cfg.rdBool(Cfg.K_INVERT_VOL, false)) down = !down;
            int delta = (int) (getResources().getDisplayMetrics().heightPixels * 0.85f);
            scroll.scrollBy(0, down ? delta : -delta);
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public void onTasksChanged() {
        // 阅读过程中不刷新列表
    }

    @Override
    public void onMessage(String msg) {
        if (toasts != null) toasts.toast(msg);
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveProgress();
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyReadingSettings();
        if (!views.isEmpty()
                && layoutWidth != getResources().getDisplayMetrics().widthPixels) {
            applyPageHeights();
        }
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        applyReadingSettings();
        applyPageHeights();
        // 横竖屏切换后页面高度全变了，缩放状态无法延续，这里复位
        if (scroll != null) scroll.resetZoom();
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        final File temp = unpackDir;
        unpackDir = null;
        try {
            DownloadEngine.get().removeListener(this);
            handler.removeCallbacksAndMessages(null);
            loader.shutdownNow();
            onlinePool.shutdownNow();
            // 不主动 recycle：返回动画/最后一帧可能仍引用这些 Bitmap，交给 GC 回收
            if (cache != null) cache.evictAll();
        } catch (Throwable t) {
            Logs.w("reader", "退出清理失败: " + t.getMessage());
        }
        if (temp != null) {
            // 退出阅读即删除解压出来的临时文件
            new Thread(new Runnable() {
                @Override
                public void run() {
                    PackUtil.deleteDir(temp);
                }
            }).start();
        }
        super.onDestroy();
    }
}
